package com.coursehub;

import com.coursehub.config.DatabaseConfig;
import com.coursehub.exception.RegistrationException;
import com.coursehub.model.DropResult;
import com.coursehub.model.EnrollmentResult;
import com.coursehub.service.RegistrationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Real PostgreSQL integration and concurrency tests verifying ACID transactions,
 * SELECT ... FOR UPDATE row locking, credit-limit serialization, duplicate-course prevention,
 * FIFO eligibility-checked waitlist promotion, and recursive prerequisite cycle detection.
 *
 * Every test cleans up the temporary rows it creates so seeded data remains untouched.
 */
class RegistrationConcurrencyIT {

    private static DatabaseConfig dbConfig;
    private static RegistrationService service;
    private static OffsetDateTime insideWindow;

    private final List<Long> tempWaitlists = new ArrayList<>();
    private final List<Long> tempEnrollmentsBySection = new ArrayList<>();
    private final List<Long> tempSections = new ArrayList<>();
    private final List<Long> tempCourses = new ArrayList<>();
    private final List<Long> tempStudents = new ArrayList<>();
    private final List<Long> tempSemesters = new ArrayList<>();

    @BeforeAll
    static void init() {
        dbConfig = new DatabaseConfig();
        service = new RegistrationService(dbConfig);
        insideWindow = OffsetDateTime.parse("2026-08-03T10:00:00+05:30");
    }

    @AfterEach
    void cleanup() throws SQLException {
        try (Connection conn = dbConfig.getConnection()) {
            for (Long sectionId : tempEnrollmentsBySection) {
                execUpdate(conn, "DELETE FROM waitlist WHERE section_id = ?", sectionId);
                execUpdate(conn, "DELETE FROM enrollments WHERE section_id = ?", sectionId);
            }
            for (Long waitlistId : tempWaitlists) {
                execUpdate(conn, "DELETE FROM waitlist WHERE waitlist_id = ?", waitlistId);
            }
            for (Long sectionId : tempSections) {
                execUpdate(conn, "DELETE FROM waitlist WHERE section_id = ?", sectionId);
                execUpdate(conn, "DELETE FROM enrollments WHERE section_id = ?", sectionId);
                execUpdate(conn, "DELETE FROM course_sections WHERE section_id = ?", sectionId);
            }
            for (Long courseId : tempCourses) {
                execUpdate(conn, "DELETE FROM course_prerequisites WHERE course_id = ? OR prerequisite_course_id = ?",
                        courseId, courseId);
                execUpdate(conn, "DELETE FROM courses WHERE course_id = ?", courseId);
            }
            for (Long studentId : tempStudents) {
                execUpdate(conn, "DELETE FROM waitlist WHERE student_id = ?", studentId);
                execUpdate(conn, "DELETE FROM enrollments WHERE student_id = ?", studentId);
                execUpdate(conn, "DELETE FROM students WHERE student_id = ?", studentId);
            }
            for (Long semesterId : tempSemesters) {
                execUpdate(conn, "DELETE FROM semesters WHERE semester_id = ?", semesterId);
            }
        }
    }

    @Test
    void concurrentLastSeatEnrollment_allowsExactlyOneWinner() throws Exception {
        long semesterId = lookupSemesterId("2026-2027", "ODD");
        long courseId = createTempCourse("TST101", 3);
        long sectionId = createTempSection(courseId, semesterId, "L1", 1);

        int competitors = 10;
        List<Long> studentIds = new ArrayList<>();
        for (int i = 0; i < competitors; i++) {
            studentIds.add(createTempStudent("RACE" + i));
        }

        ExecutorService pool = Executors.newFixedThreadPool(competitors);
        CountDownLatch ready = new CountDownLatch(competitors);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger seatFullFailures = new AtomicInteger();

        List<Future<?>> futures = new ArrayList<>();
        for (Long sid : studentIds) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    service.enrollStudent(sid, sectionId, insideWindow);
                    successes.incrementAndGet();
                } catch (RegistrationException ex) {
                    if (ex.getMessage().contains("Section is full")) {
                        seatFullFailures.incrementAndGet();
                    } else {
                        throw ex;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
        }

        ready.await();
        start.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertEquals(1, successes.get(), "Exactly 1 student must win the final seat");
        assertEquals(competitors - 1, seatFullFailures.get(), "All other 9 must fail as section full");
        assertEquals(1, countActiveEnrollments(sectionId), "DB active enrollment count must equal capacity (1)");
    }

    @Test
    void concurrentCreditLimit_preventsExceedingSemesterMaximum() throws Exception {
        long semesterId = createTempSemester("2090-2091", "ODD", 6);
        long courseA = createTempCourse("CRDA", 4);
        long courseB = createTempCourse("CRDB", 4);
        long sectionA = createTempSection(courseA, semesterId, "A", 10);
        long sectionB = createTempSection(courseB, semesterId, "A", 10);
        long studentId = createTempStudent("CRED");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger creditRejections = new AtomicInteger();

        for (long secId : new long[]{sectionA, sectionB}) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    service.enrollStudent(studentId, secId, insideWindow);
                    successes.incrementAndGet();
                } catch (RegistrationException ex) {
                    if (ex.getMessage().contains("credit limit")) {
                        creditRejections.incrementAndGet();
                    } else {
                        throw ex;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }

        ready.await();
        start.countDown();
        pool.shutdown();
        while (!pool.isTerminated()) {
            Thread.sleep(20);
        }

        assertEquals(1, successes.get(), "Only one 4-credit course should fit inside a 6-credit semester limit");
        assertEquals(1, creditRejections.get(), "Second request must be rejected for exceeding credit limit");
    }

    @Test
    void concurrentDuplicateCourseAcrossSections_allowsOnlyOne() throws Exception {
        long semesterId = lookupSemesterId("2026-2027", "ODD");
        long courseId = createTempCourse("DUP1", 3);
        long secA = createTempSection(courseId, semesterId, "A", 10);
        long secB = createTempSection(courseId, semesterId, "B", 10);
        long studentId = createTempStudent("DUP");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger duplicateRejections = new AtomicInteger();

        for (long secId : new long[]{secA, secB}) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    service.enrollStudent(studentId, secId, insideWindow);
                    successes.incrementAndGet();
                } catch (RegistrationException ex) {
                    if (ex.getMessage().contains("Already enrolled in another section")) {
                        duplicateRejections.incrementAndGet();
                    } else {
                        throw ex;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }

        ready.await();
        start.countDown();
        pool.shutdown();
        while (!pool.isTerminated()) {
            Thread.sleep(20);
        }

        assertEquals(1, successes.get(), "Student must be enrolled in only one section of the same course");
        assertEquals(1, duplicateRejections.get(), "Second section must be rejected");
    }

    @Test
    void dropAndPromote_skipsIneligibleWaitlistHeadAndPromotesNextEligible() throws Exception {
        long semesterId = lookupSemesterId("2026-2027", "ODD");
        long targetCourse = createTempCourse("WL1", 3);
        long sectionId = createTempSection(targetCourse, semesterId, "A", 1);

        long enrolledStudent = createTempStudent("WL_E");
        long ineligibleFirst = createTempStudent("WL_I");
        long eligibleSecond = createTempStudent("WL_G");

        // Enrolled student takes the only seat
        EnrollmentResult initial = service.enrollStudent(enrolledStudent, sectionId, insideWindow);
        assertEquals("ENROLLED", initial.status());

        // Put ineligibleFirst at position #1 and eligibleSecond at position #2
        long wl1 = service.joinWaitlist(ineligibleFirst, sectionId, insideWindow);
        Thread.sleep(15);
        long wl2 = service.joinWaitlist(eligibleSecond, sectionId, insideWindow);
        tempWaitlists.add(wl1);
        tempWaitlists.add(wl2);

        // Now mark ineligibleFirst INACTIVE before the drop triggers promotion
        try (Connection conn = dbConfig.getConnection()) {
            execUpdate(conn, "UPDATE students SET status = 'INACTIVE' WHERE student_id = ?", ineligibleFirst);
        }

        DropResult drop = service.dropAndPromote(enrolledStudent, sectionId, insideWindow);
        assertEquals(eligibleSecond, drop.promotedStudentId(), "Eligible #2 student should be promoted");
        assertNotNull(drop.promotedEnrollmentId());
        assertEquals(List.of(ineligibleFirst), drop.skippedStudentIds(), "Ineligible #1 should be skipped");
        assertEquals("SKIPPED", lookupWaitlistStatus(wl1));
        assertEquals("PROMOTED", lookupWaitlistStatus(wl2));
        assertEquals(1, countActiveEnrollments(sectionId));
    }

    @Test
    void addPrerequisite_rejectsIndirectCycle() throws SQLException {
        long cs101 = lookupCourseId("CS101");
        long cs401 = lookupCourseId("CS401");
        // Existing chain: CS401 -> CS301 -> CS201 -> CS101
        RegistrationException ex = assertThrows(RegistrationException.class,
                () -> service.addPrerequisite(cs101, cs401, "C"));
        assertTrue(ex.getMessage().contains("cycle"));
    }

    // --- Helper methods ---

    private long createTempCourse(String prefix, int credits) throws SQLException {
        String code = prefix + "_" + shortTag();
        try (Connection conn = dbConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                     INSERT INTO courses (course_code, course_name, credits, department_id)
                     VALUES (?, ?, ?, (SELECT department_id FROM departments WHERE department_code = 'CSE'))
                     RETURNING course_id
                     """)) {
            ps.setString(1, code);
            ps.setString(2, "Test Course " + code);
            ps.setInt(3, credits);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                long id = rs.getLong(1);
                tempCourses.add(id);
                return id;
            }
        }
    }

    private long createTempSemester(String year, String term, int maxCredits) throws SQLException {
        try (Connection conn = dbConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                     INSERT INTO semesters (
                         academic_year, term, start_date, end_date,
                         registration_start, registration_end, drop_deadline, maximum_credits, status
                     )
                     VALUES (?, ?, '2026-08-01', '2026-12-15',
                             '2026-07-01 09:00:00+05:30', '2026-08-10 17:00:00+05:30',
                             '2026-08-25 17:00:00+05:30', ?, 'OPEN')
                     RETURNING semester_id
                     """)) {
            ps.setString(1, year);
            ps.setString(2, term);
            ps.setInt(3, maxCredits);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                long id = rs.getLong(1);
                tempSemesters.add(id);
                return id;
            }
        }
    }

    private long createTempSection(long courseId, long semesterId, String sectionCode, int capacity)
            throws SQLException {
        try (Connection conn = dbConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                     INSERT INTO course_sections (course_id, semester_id, instructor_id, section_code, capacity, status)
                     VALUES (?, ?, (SELECT instructor_id FROM instructors WHERE employee_code = 'EMP001'), ?, ?, 'OPEN')
                     RETURNING section_id
                     """)) {
            ps.setLong(1, courseId);
            ps.setLong(2, semesterId);
            ps.setString(3, sectionCode);
            ps.setInt(4, capacity);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                long id = rs.getLong(1);
                tempSections.add(id);
                tempEnrollmentsBySection.add(id);
                return id;
            }
        }
    }

    private long createTempStudent(String prefix) throws SQLException {
        String tag = shortTag();
        String roll = (prefix + tag).substring(0, Math.min(20, (prefix + tag).length()));
        try (Connection conn = dbConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                     INSERT INTO students (roll_number, first_name, email, department_id, admission_year, status)
                     VALUES (?, 'TestUser', ?, (SELECT department_id FROM departments WHERE department_code = 'CSE'), 2023, 'ACTIVE')
                     RETURNING student_id
                     """)) {
            ps.setString(1, roll);
            ps.setString(2, roll.toLowerCase() + "@test.local");
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                long id = rs.getLong(1);
                tempStudents.add(id);
                return id;
            }
        }
    }

    private int countActiveEnrollments(long sectionId) throws SQLException {
        try (Connection conn = dbConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT COUNT(*) FROM enrollments WHERE section_id = ? AND status = 'ENROLLED'")) {
            ps.setLong(1, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private String lookupWaitlistStatus(long waitlistId) throws SQLException {
        try (Connection conn = dbConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT status FROM waitlist WHERE waitlist_id = ?")) {
            ps.setLong(1, waitlistId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getString(1);
            }
        }
    }

    private long lookupSemesterId(String year, String term) throws SQLException {
        try (Connection conn = dbConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT semester_id FROM semesters WHERE academic_year = ? AND term = ?")) {
            ps.setString(1, year);
            ps.setString(2, term);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private long lookupCourseId(String courseCode) throws SQLException {
        try (Connection conn = dbConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT course_id FROM courses WHERE course_code = ?")) {
            ps.setString(1, courseCode);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private static void execUpdate(Connection conn, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            ps.executeUpdate();
        }
    }

    private static String shortTag() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
    }
}

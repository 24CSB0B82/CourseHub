package com.coursehub.service;

import com.coursehub.config.DatabaseConfig;
import com.coursehub.dao.RegistrationDao;
import com.coursehub.exception.CourseHubException;
import com.coursehub.exception.EntityNotFoundException;
import com.coursehub.exception.RegistrationException;
import com.coursehub.model.AnalyticsResponse;
import com.coursehub.model.DropResult;
import com.coursehub.model.EnrollmentResult;
import com.coursehub.model.PrerequisiteGap;
import com.coursehub.model.SectionContext;
import com.coursehub.model.SectionOffering;
import com.coursehub.model.SectionView;
import com.coursehub.model.StudentSummary;
import com.coursehub.model.TimetableEntry;
import com.coursehub.model.TranscriptEntry;
import com.coursehub.model.TranscriptResponse;
import com.coursehub.model.WaitlistEntry;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Orchestrates ACID transactions, row-level locking, eligibility checks, and FIFO waitlist promotion.
 *
 * Lock Ordering Contract:
 * - enrollStudent() / joinWaitlist(): lock students row FIRST, then course_sections row (FOR UPDATE).
 * - dropAndPromote(): lock course_sections row FIRST, mark drop, then acquire waitlisted students
 *   using FOR UPDATE SKIP LOCKED to avoid circular-wait deadlocks with concurrent enrollStudent() calls.
 */
public class RegistrationService {

    private final DatabaseConfig dbConfig;
    private final RegistrationDao dao;

    public RegistrationService(DatabaseConfig dbConfig) {
        this(dbConfig, new RegistrationDao());
    }

    public RegistrationService(DatabaseConfig dbConfig, RegistrationDao dao) {
        this.dbConfig = dbConfig;
        this.dao = dao;
    }

    public List<SectionOffering> listSectionOfferings(String academicYear, String term) {
        try (Connection conn = dbConfig.getConnection()) {
            return dao.listSectionOfferings(conn, academicYear, term);
        } catch (SQLException e) {
            throw new CourseHubException("Failed to list section offerings", e);
        }
    }

    public List<TimetableEntry> getStudentTimetable(String rollNumber, String academicYear, String term) {
        try (Connection conn = dbConfig.getConnection()) {
            return dao.getStudentTimetable(conn, rollNumber, academicYear, term);
        } catch (SQLException e) {
            throw new CourseHubException("Failed to fetch timetable for " + rollNumber, e);
        }
    }

    public List<StudentSummary> listStudents() {
        try (Connection conn = dbConfig.getConnection()) {
            return dao.listStudents(conn);
        } catch (SQLException e) {
            throw new CourseHubException("Failed to list students", e);
        }
    }

    public List<SectionView> listSectionViews(String academicYear, String term, Long studentId) {
        try (Connection conn = dbConfig.getConnection()) {
            List<SectionOffering> offerings = dao.listSectionOfferings(conn, academicYear, term);
            Map<Long, String> states = studentId != null
                    ? dao.getStudentSectionStates(conn, studentId, academicYear, term)
                    : Map.of();
            return offerings.stream()
                    .map(o -> new SectionView(
                            o.sectionId(), o.courseCode(), o.courseName(), o.credits(),
                            o.sectionCode(), o.instructorName(), o.capacity(),
                            o.enrolledCount(), o.availableSeats(), o.waitingCount(),
                            o.status(), states.getOrDefault(o.sectionId(), "NONE")))
                    .toList();
        } catch (SQLException e) {
            throw new CourseHubException("Failed to list sections", e);
        }
    }

    public List<WaitlistEntry> getWaitlist(long sectionId) {
        try (Connection conn = dbConfig.getConnection()) {
            return dao.findWaitingCandidates(conn, sectionId);
        } catch (SQLException e) {
            throw new CourseHubException("Failed to fetch waitlist for section " + sectionId, e);
        }
    }

    public TranscriptResponse getTranscript(String rollNumber) {
        try (Connection conn = dbConfig.getConnection()) {
            List<TranscriptEntry> entries = dao.getTranscriptEntries(conn, rollNumber);
            int totalCredits = 0;
            BigDecimal weightedPoints = BigDecimal.ZERO;
            for (TranscriptEntry entry : entries) {
                totalCredits += entry.credits();
                weightedPoints = weightedPoints.add(
                        entry.gradePoints().multiply(BigDecimal.valueOf(entry.credits())));
            }
            BigDecimal gpa = totalCredits == 0
                    ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                    : weightedPoints.divide(BigDecimal.valueOf(totalCredits), 2, RoundingMode.HALF_UP);
            return new TranscriptResponse(rollNumber, gpa, totalCredits, entries);
        } catch (SQLException e) {
            throw new CourseHubException("Failed to fetch transcript for " + rollNumber, e);
        }
    }

    public AnalyticsResponse getAnalytics(String academicYear, String term) {
        try (Connection conn = dbConfig.getConnection()) {
            return new AnalyticsResponse(
                    dao.listSectionOfferings(conn, academicYear, term),
                    dao.getDepartmentSummaries(conn, academicYear, term),
                    dao.getCourseDemandRanking(conn, academicYear, term)
            );
        } catch (SQLException e) {
            throw new CourseHubException("Failed to compute analytics", e);
        }
    }

    public EnrollmentResult enrollStudent(long studentId, long sectionId) {
        return enrollStudent(studentId, sectionId, OffsetDateTime.now());
    }

    public EnrollmentResult enrollStudent(long studentId, long sectionId, OffsetDateTime asOf) {
        try (Connection conn = dbConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                // Step 1: Lock student row first (consistent lock order)
                String studentStatus = dao.lockStudentStatus(conn, studentId)
                        .orElseThrow(() -> new EntityNotFoundException("Student not found: " + studentId));
                if (!"ACTIVE".equals(studentStatus)) {
                    throw new RegistrationException("Student is not ACTIVE (status=" + studentStatus + ")");
                }

                // Step 2: Lock target section row only (FOR UPDATE OF cs)
                SectionContext section = dao.lockSectionContext(conn, sectionId)
                        .orElseThrow(() -> new EntityNotFoundException("Section not found: " + sectionId));

                // Step 3: Validate section/course/semester state and registration window
                validateOfferingOpen(section, asOf);

                // Step 4: Prevent duplicate record / same-course duplicate / active waitlist overlap
                if (dao.hasEnrollmentRecord(conn, studentId, sectionId)) {
                    throw new RegistrationException("Enrollment record already exists for this section");
                }
                if (dao.isActivelyWaitlisted(conn, studentId, sectionId)) {
                    throw new RegistrationException("Student is already on the waitlist for this section");
                }
                validateStudentEligibility(conn, studentId, section);

                // Step 5: Seat availability check under row lock
                int enrolled = dao.countActiveEnrollments(conn, sectionId);
                if (enrolled >= section.capacity()) {
                    throw new RegistrationException("Section is full (" + enrolled + "/" + section.capacity() + ")");
                }

                // Step 6: Insert enrollment & commit atomically
                long enrollmentId = dao.insertEnrollment(conn, studentId, sectionId);
                conn.commit();

                return new EnrollmentResult(
                        enrollmentId, studentId, sectionId, "ENROLLED",
                        "Enrolled in " + section.courseCode() + " (" + (enrolled + 1) + "/" + section.capacity() + ")"
                );
            } catch (RuntimeException | SQLException ex) {
                rollbackQuietly(conn);
                throw ex;
            }
        } catch (SQLException e) {
            throw new CourseHubException("Database error during enrollment", e);
        }
    }

    public long joinWaitlist(long studentId, long sectionId, OffsetDateTime asOf) {
        try (Connection conn = dbConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                String studentStatus = dao.lockStudentStatus(conn, studentId)
                        .orElseThrow(() -> new EntityNotFoundException("Student not found: " + studentId));
                if (!"ACTIVE".equals(studentStatus)) {
                    throw new RegistrationException("Student is not ACTIVE");
                }
                SectionContext section = dao.lockSectionContext(conn, sectionId)
                        .orElseThrow(() -> new EntityNotFoundException("Section not found: " + sectionId));

                validateOfferingOpen(section, asOf);

                if (dao.hasEnrollmentRecord(conn, studentId, sectionId)) {
                    throw new RegistrationException("Student already has an enrollment record for this section");
                }
                if (dao.isActivelyWaitlisted(conn, studentId, sectionId)) {
                    throw new RegistrationException("Student is already waiting for this section");
                }
                int enrolled = dao.countActiveEnrollments(conn, sectionId);
                if (enrolled < section.capacity()) {
                    throw new RegistrationException("Seats are still available; enroll directly instead of waitlisting");
                }
                validateStudentEligibility(conn, studentId, section);

                long waitlistId = dao.insertWaitlist(conn, studentId, sectionId);
                conn.commit();
                return waitlistId;
            } catch (RuntimeException | SQLException ex) {
                rollbackQuietly(conn);
                throw ex;
            }
        } catch (SQLException e) {
            throw new CourseHubException("Database error while joining waitlist", e);
        }
    }

    public DropResult dropAndPromote(long studentId, long sectionId, OffsetDateTime asOf) {
        try (Connection conn = dbConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                // Step 1: Lock target section row so capacity & waitlist promotion stay serialized
                SectionContext section = dao.lockSectionContext(conn, sectionId)
                        .orElseThrow(() -> new EntityNotFoundException("Section not found: " + sectionId));

                if (asOf.isAfter(section.dropDeadline())) {
                    throw new RegistrationException("Drop deadline has passed: " + section.dropDeadline());
                }

                // Step 2: Mark student's active enrollment as DROPPED (never delete academic history)
                long droppedId = dao.markEnrollmentDropped(conn, studentId, sectionId)
                        .orElseThrow(() -> new RegistrationException(
                                "No active enrollment found for student " + studentId + " in section " + sectionId));

                Long promotedStudentId = null;
                Long promotedEnrollmentId = null;
                List<Long> skippedIds = new ArrayList<>();

                // Step 3: Attempt FIFO waitlist promotion if a seat is now open
                int enrolled = dao.countActiveEnrollments(conn, sectionId);
                if (enrolled < section.capacity() && "OPEN".equals(section.sectionStatus())) {
                    List<WaitlistEntry> candidates = dao.findWaitingCandidates(conn, sectionId);
                    for (WaitlistEntry candidate : candidates) {
                        // Use SKIP LOCKED to prevent deadlocking with a concurrent enrollStudent() call
                        Optional<String> candidateStatus =
                                dao.tryLockStudentStatusSkipLocked(conn, candidate.studentId());
                        if (candidateStatus.isEmpty()) {
                            // Candidate is currently busy in another transaction; leave WAITING and check next
                            continue;
                        }
                        if (!"ACTIVE".equals(candidateStatus.get())
                                || dao.hasEnrollmentRecord(conn, candidate.studentId(), sectionId)
                                || !isCandidateEligible(conn, candidate.studentId(), section)) {
                            dao.updateWaitlistStatus(conn, candidate.waitlistId(), "SKIPPED");
                            skippedIds.add(candidate.studentId());
                            continue;
                        }

                        promotedEnrollmentId = dao.insertEnrollment(conn, candidate.studentId(), sectionId);
                        dao.updateWaitlistStatus(conn, candidate.waitlistId(), "PROMOTED");
                        promotedStudentId = candidate.studentId();
                        break;
                    }
                }

                conn.commit();
                String msg = promotedStudentId != null
                        ? "Dropped enrollment " + droppedId + "; promoted student " + promotedStudentId
                        : "Dropped enrollment " + droppedId + "; no eligible waitlisted student promoted";
                return new DropResult(droppedId, promotedStudentId, promotedEnrollmentId, skippedIds, msg);
            } catch (RuntimeException | SQLException ex) {
                rollbackQuietly(conn);
                throw ex;
            }
        } catch (SQLException e) {
            throw new CourseHubException("Database error during drop and waitlist promotion", e);
        }
    }

    public void addPrerequisite(long courseId, long prerequisiteCourseId, String minGrade) {
        try (Connection conn = dbConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                if (dao.wouldCreatePrerequisiteCycle(conn, courseId, prerequisiteCourseId)) {
                    throw new RegistrationException(
                            "Adding prerequisite would create a cycle: " + courseId + " -> " + prerequisiteCourseId);
                }
                dao.insertPrerequisite(conn, courseId, prerequisiteCourseId, minGrade);
                conn.commit();
            } catch (RuntimeException | SQLException ex) {
                rollbackQuietly(conn);
                throw ex;
            }
        } catch (SQLException e) {
            throw new CourseHubException("Failed to add prerequisite", e);
        }
    }

    private void validateOfferingOpen(SectionContext section, OffsetDateTime asOf) {
        if (!"ACTIVE".equals(section.courseStatus())) {
            throw new RegistrationException("Course is not ACTIVE: " + section.courseCode());
        }
        if (!"OPEN".equals(section.sectionStatus())) {
            throw new RegistrationException("Section is not OPEN (status=" + section.sectionStatus() + ")");
        }
        if (!"OPEN".equals(section.semesterStatus())) {
            throw new RegistrationException("Semester is not OPEN (status=" + section.semesterStatus() + ")");
        }
        if (asOf.isBefore(section.registrationStart()) || asOf.isAfter(section.registrationEnd())) {
            throw new RegistrationException("Outside semester registration window ("
                    + section.registrationStart() + " to " + section.registrationEnd() + ")");
        }
    }

    private void validateStudentEligibility(Connection conn, long studentId, SectionContext section)
            throws SQLException {
        if (dao.isEnrolledInCourse(conn, studentId, section.courseId(), section.semesterId())) {
            throw new RegistrationException("Already enrolled in another section of " + section.courseCode());
        }

        List<PrerequisiteGap> gaps = dao.findMissingPrerequisites(conn, studentId, section.courseId());
        if (!gaps.isEmpty()) {
            String detail = gaps.stream()
                    .map(g -> g.prerequisiteCourseCode() + " (min " + g.requiredGrade() + ")")
                    .collect(Collectors.joining(", "));
            throw new RegistrationException("Missing prerequisites: " + detail);
        }

        int currentCredits = dao.getActiveCredits(conn, studentId, section.semesterId());
        if (currentCredits + section.credits() > section.maxCredits()) {
            throw new RegistrationException("Semester credit limit exceeded ("
                    + currentCredits + " + " + section.credits() + " > " + section.maxCredits() + ")");
        }

        if (dao.hasTimetableConflict(conn, studentId, section.sectionId(), section.semesterId())) {
            throw new RegistrationException("Timetable conflict with an existing enrolled section");
        }
    }

    private boolean isCandidateEligible(Connection conn, long studentId, SectionContext section) throws SQLException {
        try {
            validateStudentEligibility(conn, studentId, section);
            return true;
        } catch (RegistrationException ex) {
            return false;
        }
    }

    private static void rollbackQuietly(Connection conn) {
        try {
            conn.rollback();
        } catch (SQLException ignored) {
            // Preserve the original failure
        }
    }
}

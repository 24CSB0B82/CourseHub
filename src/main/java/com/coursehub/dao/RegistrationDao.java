package com.coursehub.dao;

import com.coursehub.model.CourseDemand;
import com.coursehub.model.DepartmentSummary;
import com.coursehub.model.PrerequisiteGap;
import com.coursehub.model.SectionContext;
import com.coursehub.model.SectionOffering;
import com.coursehub.model.StudentSummary;
import com.coursehub.model.TimetableEntry;
import com.coursehub.model.TranscriptEntry;
import com.coursehub.model.WaitlistEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Pure JDBC Data Access Object for CourseHub.
 * Every method accepts an explicit Connection so the Service layer owns transaction boundaries.
 */
public class RegistrationDao {

    public Optional<String> lockStudentStatus(Connection conn, long studentId) throws SQLException {
        String sql = "SELECT status FROM students WHERE student_id = ? FOR UPDATE";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getString("status")) : Optional.empty();
            }
        }
    }

    /**
     * Non-blocking student row lock used during waitlist promotion to avoid lock-order deadlocks
     * with concurrent enrollStudent() calls (which lock student -> section).
     */
    public Optional<String> tryLockStudentStatusSkipLocked(Connection conn, long studentId) throws SQLException {
        String sql = "SELECT status FROM students WHERE student_id = ? FOR UPDATE SKIP LOCKED";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getString("status")) : Optional.empty();
            }
        }
    }

    /**
     * Locks only the target course_sections row (FOR UPDATE OF cs), avoiding unnecessary locks
     * on shared parent courses or semesters rows.
     */
    public Optional<SectionContext> lockSectionContext(Connection conn, long sectionId) throws SQLException {
        String sql = """
                SELECT
                    cs.section_id,
                    cs.course_id,
                    c.course_code,
                    c.credits,
                    cs.semester_id,
                    cs.status       AS section_status,
                    cs.capacity,
                    c.status        AS course_status,
                    s.status        AS semester_status,
                    s.registration_start,
                    s.registration_end,
                    s.drop_deadline,
                    s.maximum_credits
                FROM course_sections cs
                JOIN courses c   ON cs.course_id = c.course_id
                JOIN semesters s ON cs.semester_id = s.semester_id
                WHERE cs.section_id = ?
                FOR UPDATE OF cs
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new SectionContext(
                        rs.getLong("section_id"),
                        rs.getLong("course_id"),
                        rs.getString("course_code"),
                        rs.getInt("credits"),
                        rs.getLong("semester_id"),
                        rs.getString("section_status"),
                        rs.getInt("capacity"),
                        rs.getString("course_status"),
                        rs.getString("semester_status"),
                        rs.getObject("registration_start", OffsetDateTime.class),
                        rs.getObject("registration_end", OffsetDateTime.class),
                        rs.getObject("drop_deadline", OffsetDateTime.class),
                        rs.getInt("maximum_credits")
                ));
            }
        }
    }

    public int countActiveEnrollments(Connection conn, long sectionId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM enrollments WHERE section_id = ? AND status = 'ENROLLED'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public int getActiveCredits(Connection conn, long studentId, long semesterId) throws SQLException {
        String sql = """
                SELECT COALESCE(SUM(c.credits), 0)
                FROM enrollments e
                JOIN course_sections cs ON e.section_id = cs.section_id
                JOIN courses c          ON cs.course_id = c.course_id
                WHERE e.student_id = ?
                  AND cs.semester_id = ?
                  AND e.status = 'ENROLLED'
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            ps.setLong(2, semesterId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public boolean isEnrolledInCourse(Connection conn, long studentId, long courseId, long semesterId) throws SQLException {
        String sql = """
                SELECT EXISTS (
                    SELECT 1
                    FROM enrollments e
                    JOIN course_sections cs ON e.section_id = cs.section_id
                    WHERE e.student_id = ?
                      AND cs.course_id = ?
                      AND cs.semester_id = ?
                      AND e.status = 'ENROLLED'
                )
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            ps.setLong(2, courseId);
            ps.setLong(3, semesterId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }

    public boolean hasEnrollmentRecord(Connection conn, long studentId, long sectionId) throws SQLException {
        String sql = "SELECT EXISTS (SELECT 1 FROM enrollments WHERE student_id = ? AND section_id = ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            ps.setLong(2, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }

    public boolean isActivelyWaitlisted(Connection conn, long studentId, long sectionId) throws SQLException {
        String sql = """
                SELECT EXISTS (
                    SELECT 1
                    FROM waitlist
                    WHERE student_id = ?
                      AND section_id = ?
                      AND status = 'WAITING'
                )
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            ps.setLong(2, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }

    public List<PrerequisiteGap> findMissingPrerequisites(Connection conn, long studentId, long courseId)
            throws SQLException {
        String sql = """
                SELECT
                    req_c.course_code                AS missing_code,
                    cp.minimum_grade                 AS required_grade,
                    min_gs.grade_points              AS required_points,
                    COALESCE(best.best_points, 0.00) AS student_best_points
                FROM course_prerequisites cp
                JOIN courses req_c      ON cp.prerequisite_course_id = req_c.course_id
                JOIN grade_scale min_gs ON cp.minimum_grade = min_gs.grade
                LEFT JOIN (
                    SELECT cs.course_id, MAX(gs.grade_points) AS best_points
                    FROM enrollments e
                    JOIN course_sections cs ON e.section_id = cs.section_id
                    JOIN grade_scale gs     ON e.final_grade = gs.grade
                    WHERE e.student_id = ?
                      AND e.status = 'COMPLETED'
                    GROUP BY cs.course_id
                ) best ON best.course_id = cp.prerequisite_course_id
                WHERE cp.course_id = ?
                  AND COALESCE(best.best_points, -1) < min_gs.grade_points
                ORDER BY req_c.course_code
                """;
        List<PrerequisiteGap> gaps = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            ps.setLong(2, courseId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    gaps.add(new PrerequisiteGap(
                            rs.getString("missing_code"),
                            rs.getString("required_grade"),
                            rs.getBigDecimal("required_points"),
                            rs.getBigDecimal("student_best_points")
                    ));
                }
            }
        }
        return gaps;
    }

    public boolean hasTimetableConflict(Connection conn, long studentId, long targetSectionId, long semesterId)
            throws SQLException {
        String sql = """
                SELECT EXISTS (
                    SELECT 1
                    FROM enrollments e
                    JOIN course_sections existing_cs ON e.section_id = existing_cs.section_id
                    JOIN section_meetings em         ON existing_cs.section_id = em.section_id
                    JOIN section_meetings tm
                        ON tm.section_id = ?
                       AND tm.day_of_week = em.day_of_week
                       AND em.start_time < tm.end_time
                       AND tm.start_time < em.end_time
                    WHERE e.student_id = ?
                      AND existing_cs.semester_id = ?
                      AND e.status = 'ENROLLED'
                )
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, targetSectionId);
            ps.setLong(2, studentId);
            ps.setLong(3, semesterId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }

    public boolean wouldCreatePrerequisiteCycle(Connection conn, long courseId, long prerequisiteCourseId)
            throws SQLException {
        if (courseId == prerequisiteCourseId) {
            return true;
        }
        String sql = """
                WITH RECURSIVE reachable AS (
                    SELECT cp.prerequisite_course_id AS next_course_id,
                           ARRAY[cp.course_id, cp.prerequisite_course_id] AS path
                    FROM course_prerequisites cp
                    WHERE cp.course_id = ?

                    UNION ALL

                    SELECT cp.prerequisite_course_id,
                           r.path || cp.prerequisite_course_id
                    FROM reachable r
                    JOIN course_prerequisites cp ON r.next_course_id = cp.course_id
                    WHERE NOT (cp.prerequisite_course_id = ANY(r.path))
                )
                SELECT EXISTS (
                    SELECT 1 FROM reachable WHERE next_course_id = ?
                )
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, prerequisiteCourseId);
            ps.setLong(2, courseId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }

    public void insertPrerequisite(Connection conn, long courseId, long prerequisiteCourseId, String minGrade)
            throws SQLException {
        String sql = """
                INSERT INTO course_prerequisites (course_id, prerequisite_course_id, minimum_grade)
                VALUES (?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, courseId);
            ps.setLong(2, prerequisiteCourseId);
            ps.setString(3, minGrade);
            ps.executeUpdate();
        }
    }

    public long insertEnrollment(Connection conn, long studentId, long sectionId) throws SQLException {
        String sql = """
                INSERT INTO enrollments (student_id, section_id, status)
                VALUES (?, ?, 'ENROLLED')
                RETURNING enrollment_id
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            ps.setLong(2, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong("enrollment_id");
            }
        }
    }

    public Optional<Long> markEnrollmentDropped(Connection conn, long studentId, long sectionId) throws SQLException {
        String sql = """
                UPDATE enrollments
                SET status = 'DROPPED',
                    dropped_at = CURRENT_TIMESTAMP
                WHERE student_id = ?
                  AND section_id = ?
                  AND status = 'ENROLLED'
                RETURNING enrollment_id
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            ps.setLong(2, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong("enrollment_id")) : Optional.empty();
            }
        }
    }

    public long insertWaitlist(Connection conn, long studentId, long sectionId) throws SQLException {
        String sql = """
                INSERT INTO waitlist (student_id, section_id, status)
                VALUES (?, ?, 'WAITING')
                RETURNING waitlist_id
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            ps.setLong(2, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong("waitlist_id");
            }
        }
    }

    public List<WaitlistEntry> findWaitingCandidates(Connection conn, long sectionId) throws SQLException {
        String sql = """
                SELECT
                    w.waitlist_id,
                    w.section_id,
                    w.student_id,
                    st.roll_number,
                    st.first_name,
                    w.joined_at,
                    ROW_NUMBER() OVER (ORDER BY w.joined_at, w.waitlist_id) AS fifo_position,
                    w.status
                FROM waitlist w
                JOIN students st ON w.student_id = st.student_id
                WHERE w.section_id = ?
                  AND w.status = 'WAITING'
                ORDER BY w.joined_at, w.waitlist_id
                """;
        List<WaitlistEntry> entries = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, sectionId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    entries.add(new WaitlistEntry(
                            rs.getLong("waitlist_id"),
                            rs.getLong("section_id"),
                            rs.getLong("student_id"),
                            rs.getString("roll_number"),
                            rs.getString("first_name"),
                            rs.getObject("joined_at", OffsetDateTime.class),
                            rs.getInt("fifo_position"),
                            rs.getString("status")
                    ));
                }
            }
        }
        return entries;
    }

    public void updateWaitlistStatus(Connection conn, long waitlistId, String status) throws SQLException {
        String sql = "UPDATE waitlist SET status = ? WHERE waitlist_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setLong(2, waitlistId);
            ps.executeUpdate();
        }
    }

    public List<SectionOffering> listSectionOfferings(Connection conn, String academicYear, String term)
            throws SQLException {
        String sql = """
                SELECT
                    cs.section_id,
                    c.course_code,
                    c.course_name,
                    c.credits,
                    cs.section_code,
                    i.first_name || ' ' || COALESCE(i.last_name, '') AS instructor_name,
                    cs.capacity,
                    COUNT(DISTINCT e.enrollment_id) FILTER (WHERE e.status = 'ENROLLED') AS enrolled_count,
                    cs.capacity - COUNT(DISTINCT e.enrollment_id) FILTER (WHERE e.status = 'ENROLLED') AS available_seats,
                    COUNT(DISTINCT w.waitlist_id) FILTER (WHERE w.status = 'WAITING') AS waiting_count,
                    cs.status
                FROM course_sections cs
                JOIN courses c          ON cs.course_id = c.course_id
                JOIN semesters s        ON cs.semester_id = s.semester_id
                JOIN instructors i      ON cs.instructor_id = i.instructor_id
                LEFT JOIN enrollments e ON e.section_id = cs.section_id
                LEFT JOIN waitlist w    ON w.section_id = cs.section_id
                WHERE s.academic_year = ?
                  AND s.term = ?
                GROUP BY cs.section_id, c.course_code, c.course_name, c.credits,
                         cs.section_code, i.first_name, i.last_name, cs.capacity, cs.status
                ORDER BY c.course_code, cs.section_code
                """;
        List<SectionOffering> results = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, academicYear);
            ps.setString(2, term);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(new SectionOffering(
                            rs.getLong("section_id"),
                            rs.getString("course_code"),
                            rs.getString("course_name"),
                            rs.getInt("credits"),
                            rs.getString("section_code"),
                            rs.getString("instructor_name").trim(),
                            rs.getInt("capacity"),
                            rs.getInt("enrolled_count"),
                            rs.getInt("available_seats"),
                            rs.getInt("waiting_count"),
                            rs.getString("status")
                    ));
                }
            }
        }
        return results;
    }

    public List<TimetableEntry> getStudentTimetable(
            Connection conn, String rollNumber, String academicYear, String term) throws SQLException {
        String sql = """
                SELECT
                    c.course_code,
                    cs.section_code,
                    sm.day_of_week,
                    sm.start_time,
                    sm.end_time,
                    sm.room
                FROM enrollments e
                JOIN students st        ON e.student_id = st.student_id
                JOIN course_sections cs ON e.section_id = cs.section_id
                JOIN courses c          ON cs.course_id = c.course_id
                JOIN semesters s        ON cs.semester_id = s.semester_id
                JOIN section_meetings sm ON cs.section_id = sm.section_id
                WHERE st.roll_number = ?
                  AND s.academic_year = ?
                  AND s.term = ?
                  AND e.status = 'ENROLLED'
                ORDER BY
                    array_position(ARRAY['MON','TUE','WED','THU','FRI','SAT','SUN'], sm.day_of_week),
                    sm.start_time
                """;
        List<TimetableEntry> entries = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, rollNumber);
            ps.setString(2, academicYear);
            ps.setString(3, term);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    entries.add(new TimetableEntry(
                            rs.getString("course_code"),
                            rs.getString("section_code"),
                            rs.getString("day_of_week"),
                            rs.getTime("start_time").toLocalTime(),
                            rs.getTime("end_time").toLocalTime(),
                            rs.getString("room")
                    ));
                }
            }
        }
        return entries;
    }

    public List<StudentSummary> listStudents(Connection conn) throws SQLException {
        String sql = """
                SELECT
                    st.student_id,
                    st.roll_number,
                    st.first_name || ' ' || COALESCE(st.last_name, '') AS full_name,
                    d.department_code,
                    st.status
                FROM students st
                JOIN departments d ON st.department_id = d.department_id
                ORDER BY st.roll_number
                """;
        List<StudentSummary> students = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                students.add(new StudentSummary(
                        rs.getLong("student_id"),
                        rs.getString("roll_number"),
                        rs.getString("full_name").trim(),
                        rs.getString("department_code"),
                        rs.getString("status")
                ));
            }
        }
        return students;
    }

    public Map<Long, String> getStudentSectionStates(Connection conn, long studentId, String academicYear, String term)
            throws SQLException {
        Map<Long, String> states = new HashMap<>();
        String enrollSql = """
                SELECT e.section_id, e.status
                FROM enrollments e
                JOIN course_sections cs ON e.section_id = cs.section_id
                JOIN semesters s        ON cs.semester_id = s.semester_id
                WHERE e.student_id = ?
                  AND s.academic_year = ?
                  AND s.term = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(enrollSql)) {
            ps.setLong(1, studentId);
            ps.setString(2, academicYear);
            ps.setString(3, term);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    states.put(rs.getLong("section_id"), rs.getString("status"));
                }
            }
        }
        String waitSql = """
                SELECT w.section_id
                FROM waitlist w
                JOIN course_sections cs ON w.section_id = cs.section_id
                JOIN semesters s        ON cs.semester_id = s.semester_id
                WHERE w.student_id = ?
                  AND s.academic_year = ?
                  AND s.term = ?
                  AND w.status = 'WAITING'
                """;
        try (PreparedStatement ps = conn.prepareStatement(waitSql)) {
            ps.setLong(1, studentId);
            ps.setString(2, academicYear);
            ps.setString(3, term);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    states.putIfAbsent(rs.getLong("section_id"), "WAITLISTED");
                }
            }
        }
        return states;
    }

    public List<TranscriptEntry> getTranscriptEntries(Connection conn, String rollNumber) throws SQLException {
        String sql = """
                SELECT
                    s.academic_year,
                    s.term,
                    c.course_code,
                    c.course_name,
                    c.credits,
                    e.final_grade,
                    gs.grade_points
                FROM enrollments e
                JOIN students st        ON e.student_id = st.student_id
                JOIN course_sections cs ON e.section_id = cs.section_id
                JOIN courses c          ON cs.course_id = c.course_id
                JOIN semesters s        ON cs.semester_id = s.semester_id
                JOIN grade_scale gs     ON e.final_grade = gs.grade
                WHERE st.roll_number = ?
                  AND e.status = 'COMPLETED'
                ORDER BY s.academic_year, s.term, c.course_code
                """;
        List<TranscriptEntry> entries = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, rollNumber);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    entries.add(new TranscriptEntry(
                            rs.getString("academic_year"),
                            rs.getString("term"),
                            rs.getString("course_code"),
                            rs.getString("course_name"),
                            rs.getInt("credits"),
                            rs.getString("final_grade"),
                            rs.getBigDecimal("grade_points")
                    ));
                }
            }
        }
        return entries;
    }

    public List<DepartmentSummary> getDepartmentSummaries(Connection conn, String academicYear, String term)
            throws SQLException {
        String sql = """
                WITH current_sections AS (
                    SELECT cs.section_id, cs.course_id
                    FROM course_sections cs
                    JOIN semesters s ON cs.semester_id = s.semester_id
                    WHERE s.academic_year = ?
                      AND s.term = ?
                )
                SELECT
                    d.department_code,
                    d.department_name,
                    COUNT(DISTINCT cs.course_id) AS courses_offered,
                    COUNT(DISTINCT e.enrollment_id) FILTER (WHERE e.status = 'ENROLLED') AS active_enrollments,
                    COUNT(DISTINCT e.student_id)    FILTER (WHERE e.status = 'ENROLLED') AS distinct_students
                FROM departments d
                LEFT JOIN courses c           ON c.department_id = d.department_id
                LEFT JOIN current_sections cs ON cs.course_id = c.course_id
                LEFT JOIN enrollments e       ON e.section_id = cs.section_id
                GROUP BY d.department_code, d.department_name
                ORDER BY active_enrollments DESC, d.department_code
                """;
        List<DepartmentSummary> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, academicYear);
            ps.setString(2, term);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new DepartmentSummary(
                            rs.getString("department_code"),
                            rs.getString("department_name"),
                            rs.getInt("courses_offered"),
                            rs.getInt("active_enrollments"),
                            rs.getInt("distinct_students")
                    ));
                }
            }
        }
        return list;
    }

    public List<CourseDemand> getCourseDemandRanking(Connection conn, String academicYear, String term)
            throws SQLException {
        String sql = """
                WITH demand AS (
                    SELECT
                        c.course_code,
                        c.course_name,
                        COUNT(DISTINCT e.enrollment_id) FILTER (WHERE e.status = 'ENROLLED') AS enrolled,
                        COUNT(DISTINCT w.waitlist_id)   FILTER (WHERE w.status = 'WAITING')  AS waitlisted
                    FROM courses c
                    JOIN course_sections cs ON cs.course_id = c.course_id
                    JOIN semesters s        ON cs.semester_id = s.semester_id
                    LEFT JOIN enrollments e ON e.section_id = cs.section_id
                    LEFT JOIN waitlist w    ON w.section_id = cs.section_id
                    WHERE s.academic_year = ?
                      AND s.term = ?
                    GROUP BY c.course_code, c.course_name
                )
                SELECT
                    DENSE_RANK() OVER (ORDER BY (enrolled + waitlisted) DESC) AS demand_rank,
                    course_code,
                    course_name,
                    enrolled,
                    waitlisted,
                    (enrolled + waitlisted) AS total_demand
                FROM demand
                ORDER BY demand_rank, course_code
                """;
        List<CourseDemand> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, academicYear);
            ps.setString(2, term);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new CourseDemand(
                            rs.getInt("demand_rank"),
                            rs.getString("course_code"),
                            rs.getString("course_name"),
                            rs.getInt("enrolled"),
                            rs.getInt("waitlisted"),
                            rs.getInt("total_demand")
                    ));
                }
            }
        }
        return list;
    }
}

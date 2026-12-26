-- ==========================================================
-- CourseHub — Phase 7: B-Tree Indexes
-- PostgreSQL auto-indexes PRIMARY KEY and UNIQUE constraints,
-- NOT foreign keys or composite filter/sort columns.
-- ==========================================================

-- Foreign-key lookup indexes
CREATE INDEX IF NOT EXISTS idx_students_department_id
    ON students (department_id);

CREATE INDEX IF NOT EXISTS idx_instructors_department_id
    ON instructors (department_id);

CREATE INDEX IF NOT EXISTS idx_courses_department_id
    ON courses (department_id);

CREATE INDEX IF NOT EXISTS idx_course_sections_semester_id
    ON course_sections (semester_id);

CREATE INDEX IF NOT EXISTS idx_course_sections_instructor_id
    ON course_sections (instructor_id);

CREATE INDEX IF NOT EXISTS idx_section_meetings_section_id
    ON section_meetings (section_id);

-- Composite indexes matching hot registration & analytics queries
-- Leading column matches equality predicate; trailing columns support filter/ORDER BY
CREATE INDEX IF NOT EXISTS idx_enrollments_section_status
    ON enrollments (section_id, status);

CREATE INDEX IF NOT EXISTS idx_enrollments_student_status
    ON enrollments (student_id, status);

-- Supports FIFO waitlist lookup without an extra Sort node
CREATE INDEX IF NOT EXISTS idx_waitlist_section_status_fifo
    ON waitlist (section_id, status, joined_at, waitlist_id);

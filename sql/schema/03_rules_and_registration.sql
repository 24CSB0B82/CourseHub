-- ==========================================================
-- CourseHub — Phase 2, Group 3
-- Grade scale, Prerequisites, Enrollments, and Waitlist
-- Tables: grade_scale, course_prerequisites, enrollments, waitlist
-- ==========================================================

-- 8. Grade Scale
CREATE TABLE grade_scale (
    grade        VARCHAR(5)   NOT NULL,
    grade_points NUMERIC(4,2) NOT NULL,

    CONSTRAINT pk_grade_scale
        PRIMARY KEY (grade),

    CONSTRAINT chk_grade_scale_points
        CHECK (grade_points >= 0)
);

-- 9. Course Prerequisites (self-referencing M:N on courses)
CREATE TABLE course_prerequisites (
    course_id              BIGINT     NOT NULL,
    prerequisite_course_id BIGINT     NOT NULL,
    minimum_grade          VARCHAR(5) NOT NULL,

    CONSTRAINT pk_course_prerequisites
        PRIMARY KEY (course_id, prerequisite_course_id),

    CONSTRAINT fk_prereq_course
        FOREIGN KEY (course_id)
        REFERENCES courses (course_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_prereq_required_course
        FOREIGN KEY (prerequisite_course_id)
        REFERENCES courses (course_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_prereq_min_grade
        FOREIGN KEY (minimum_grade)
        REFERENCES grade_scale (grade)
        ON DELETE RESTRICT,

    CONSTRAINT chk_prereq_not_self
        CHECK (course_id <> prerequisite_course_id)
);

-- 10. Enrollments (durable academic record; replaces separate history table)
CREATE TABLE enrollments (
    enrollment_id   BIGINT GENERATED ALWAYS AS IDENTITY,
    student_id      BIGINT      NOT NULL,
    section_id      BIGINT      NOT NULL,
    enrollment_date TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status          VARCHAR(20) NOT NULL DEFAULT 'ENROLLED',
    final_grade     VARCHAR(5),
    dropped_at      TIMESTAMPTZ,

    CONSTRAINT pk_enrollments
        PRIMARY KEY (enrollment_id),

    CONSTRAINT uq_enrollments_student_section
        UNIQUE (student_id, section_id),

    CONSTRAINT fk_enrollments_student
        FOREIGN KEY (student_id)
        REFERENCES students (student_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_enrollments_section
        FOREIGN KEY (section_id)
        REFERENCES course_sections (section_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_enrollments_grade
        FOREIGN KEY (final_grade)
        REFERENCES grade_scale (grade)
        ON DELETE RESTRICT,

    CONSTRAINT chk_enrollments_status
        CHECK (status IN ('ENROLLED', 'COMPLETED', 'DROPPED', 'WITHDRAWN')),

    CONSTRAINT chk_enrollments_grade_only_when_completed
        CHECK (
            (status = 'COMPLETED' AND final_grade IS NOT NULL)
            OR (status <> 'COMPLETED' AND final_grade IS NULL)
        ),

    CONSTRAINT chk_enrollments_dropped_at
        CHECK (
            (status = 'DROPPED' AND dropped_at IS NOT NULL)
            OR (status IN ('ENROLLED', 'COMPLETED') AND dropped_at IS NULL)
            OR (status = 'WITHDRAWN')
        )
);

-- 11. Waitlist (FIFO ordered by joined_at, waitlist_id)
CREATE TABLE waitlist (
    waitlist_id BIGINT GENERATED ALWAYS AS IDENTITY,
    student_id  BIGINT      NOT NULL,
    section_id  BIGINT      NOT NULL,
    joined_at   TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status      VARCHAR(20) NOT NULL DEFAULT 'WAITING',

    CONSTRAINT pk_waitlist
        PRIMARY KEY (waitlist_id),

    CONSTRAINT uq_waitlist_student_section
        UNIQUE (student_id, section_id),

    CONSTRAINT fk_waitlist_student
        FOREIGN KEY (student_id)
        REFERENCES students (student_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_waitlist_section
        FOREIGN KEY (section_id)
        REFERENCES course_sections (section_id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_waitlist_status
        CHECK (status IN ('WAITING', 'PROMOTED', 'CANCELLED', 'SKIPPED'))
);

-- ==========================================================
-- CourseHub — Phase 2, Group 2
-- Semesters, Course Sections, and Section Meetings
-- Tables: semesters, course_sections, section_meetings
-- ==========================================================

-- 5. Semesters
CREATE TABLE semesters (
    semester_id        BIGINT GENERATED ALWAYS AS IDENTITY,
    academic_year      VARCHAR(9)  NOT NULL,
    term               VARCHAR(10) NOT NULL,
    start_date         DATE        NOT NULL,
    end_date           DATE        NOT NULL,
    registration_start TIMESTAMPTZ NOT NULL,
    registration_end   TIMESTAMPTZ NOT NULL,
    drop_deadline      TIMESTAMPTZ NOT NULL,
    maximum_credits    SMALLINT    NOT NULL,
    status             VARCHAR(20) NOT NULL DEFAULT 'PLANNED',

    CONSTRAINT pk_semesters
        PRIMARY KEY (semester_id),

    CONSTRAINT uq_semesters_year_term
        UNIQUE (academic_year, term),

    CONSTRAINT chk_semesters_academic_year_format
        CHECK (academic_year ~ '^[0-9]{4}-[0-9]{4}$'),

    CONSTRAINT chk_semesters_term
        CHECK (term IN ('ODD', 'EVEN', 'SUMMER')),

    CONSTRAINT chk_semesters_dates
        CHECK (start_date < end_date),

    CONSTRAINT chk_semesters_registration_window
        CHECK (registration_start < registration_end),

    CONSTRAINT chk_semesters_drop_deadline
        CHECK (drop_deadline >= registration_start),

    CONSTRAINT chk_semesters_max_credits
        CHECK (maximum_credits > 0),

    CONSTRAINT chk_semesters_status
        CHECK (status IN ('PLANNED', 'OPEN', 'CLOSED'))
);

-- 6. Course Sections
CREATE TABLE course_sections (
    section_id    BIGINT GENERATED ALWAYS AS IDENTITY,
    course_id     BIGINT      NOT NULL,
    semester_id   BIGINT      NOT NULL,
    instructor_id BIGINT      NOT NULL,
    section_code  VARCHAR(10) NOT NULL,
    capacity      INTEGER     NOT NULL,
    status        VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    created_at    TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_course_sections
        PRIMARY KEY (section_id),

    CONSTRAINT uq_course_sections_offering
        UNIQUE (course_id, semester_id, section_code),

    CONSTRAINT fk_sections_course
        FOREIGN KEY (course_id)
        REFERENCES courses (course_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_sections_semester
        FOREIGN KEY (semester_id)
        REFERENCES semesters (semester_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_sections_instructor
        FOREIGN KEY (instructor_id)
        REFERENCES instructors (instructor_id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_sections_capacity
        CHECK (capacity > 0),

    CONSTRAINT chk_sections_status
        CHECK (status IN ('OPEN', 'CLOSED', 'CANCELLED'))
);

-- 7. Section Meetings
CREATE TABLE section_meetings (
    meeting_id  BIGINT GENERATED ALWAYS AS IDENTITY,
    section_id  BIGINT      NOT NULL,
    day_of_week VARCHAR(10) NOT NULL,
    start_time  TIME        NOT NULL,
    end_time    TIME        NOT NULL,
    room        VARCHAR(30) NOT NULL,

    CONSTRAINT pk_section_meetings
        PRIMARY KEY (meeting_id),

    CONSTRAINT uq_section_meetings_slot
        UNIQUE (section_id, day_of_week, start_time),

    CONSTRAINT fk_meetings_section
        FOREIGN KEY (section_id)
        REFERENCES course_sections (section_id)
        ON DELETE CASCADE,

    CONSTRAINT chk_meetings_day_of_week
        CHECK (day_of_week IN ('MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN')),

    CONSTRAINT chk_meetings_time_range
        CHECK (start_time < end_time)
);

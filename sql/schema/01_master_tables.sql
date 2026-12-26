-- ==========================================================
-- CourseHub — Phase 2, Group 1
-- Organizational and academic master tables
-- Tables: departments, students, instructors, courses
-- ==========================================================

-- 1. Departments
CREATE TABLE departments (
    department_id   BIGINT GENERATED ALWAYS AS IDENTITY,
    department_code VARCHAR(10)  NOT NULL,
    department_name VARCHAR(100) NOT NULL,
    office_location VARCHAR(100),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_departments
        PRIMARY KEY (department_id),

    CONSTRAINT uq_departments_code
        UNIQUE (department_code)
);

-- 2. Students
CREATE TABLE students (
    student_id     BIGINT GENERATED ALWAYS AS IDENTITY,
    roll_number    VARCHAR(20)  NOT NULL,
    first_name     VARCHAR(50)  NOT NULL,
    last_name      VARCHAR(50),
    email          VARCHAR(255) NOT NULL,
    department_id  BIGINT       NOT NULL,
    admission_year SMALLINT     NOT NULL,
    status         VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_students
        PRIMARY KEY (student_id),

    CONSTRAINT uq_students_roll_number
        UNIQUE (roll_number),

    CONSTRAINT uq_students_email
        UNIQUE (email),

    CONSTRAINT fk_students_department
        FOREIGN KEY (department_id)
        REFERENCES departments (department_id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_students_status
        CHECK (status IN ('ACTIVE', 'INACTIVE', 'GRADUATED')),

    CONSTRAINT chk_students_admission_year
        CHECK (admission_year BETWEEN 2000 AND 2100)
);

-- 3. Instructors
CREATE TABLE instructors (
    instructor_id BIGINT GENERATED ALWAYS AS IDENTITY,
    employee_code VARCHAR(20)  NOT NULL,
    first_name    VARCHAR(50)  NOT NULL,
    last_name     VARCHAR(50),
    email         VARCHAR(255) NOT NULL,
    department_id BIGINT       NOT NULL,
    designation   VARCHAR(50),
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_instructors
        PRIMARY KEY (instructor_id),

    CONSTRAINT uq_instructors_employee_code
        UNIQUE (employee_code),

    CONSTRAINT uq_instructors_email
        UNIQUE (email),

    CONSTRAINT fk_instructors_department
        FOREIGN KEY (department_id)
        REFERENCES departments (department_id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_instructors_status
        CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

-- 4. Courses
CREATE TABLE courses (
    course_id     BIGINT GENERATED ALWAYS AS IDENTITY,
    course_code   VARCHAR(20)  NOT NULL,
    course_name   VARCHAR(120) NOT NULL,
    credits       SMALLINT     NOT NULL,
    department_id BIGINT       NOT NULL,
    description   TEXT,
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_courses
        PRIMARY KEY (course_id),

    CONSTRAINT uq_courses_code
        UNIQUE (course_code),

    CONSTRAINT fk_courses_department
        FOREIGN KEY (department_id)
        REFERENCES departments (department_id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_courses_credits
        CHECK (credits > 0),

    CONSTRAINT chk_courses_status
        CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

-- ==========================================================
-- CourseHub — Phase 2, Group 1 Sample Data
-- ==========================================================

INSERT INTO departments (department_code, department_name, office_location)
VALUES
    ('CSE', 'Computer Science and Engineering', 'Block A'),
    ('ECE', 'Electronics and Communication Engineering', 'Block B');

INSERT INTO students (
    roll_number,
    first_name,
    last_name,
    email,
    department_id,
    admission_year
)
VALUES (
    'CS23B001',
    'Rahul',
    'Kumar',
    'rahul@example.com',
    (SELECT department_id FROM departments WHERE department_code = 'CSE'),
    2023
);

INSERT INTO instructors (
    employee_code,
    first_name,
    last_name,
    email,
    department_id,
    designation
)
VALUES (
    'EMP001',
    'Anand',
    'Sharma',
    'anand@example.com',
    (SELECT department_id FROM departments WHERE department_code = 'CSE'),
    'Assistant Professor'
);

INSERT INTO courses (
    course_code,
    course_name,
    credits,
    department_id,
    description
)
VALUES (
    'CS301',
    'Database Management Systems',
    4,
    (SELECT department_id FROM departments WHERE department_code = 'CSE'),
    'Introduction to database systems'
);

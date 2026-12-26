-- ==========================================================
-- CourseHub — Phase 2, Group 3 Sample Data
-- Expands catalog, students, history, prerequisites, and waitlist
-- so all Phase 3 analytical & eligibility queries return real data.
-- ==========================================================

-- 1. Grade scale
INSERT INTO grade_scale (grade, grade_points)
VALUES
    ('A', 10.00),
    ('B',  8.00),
    ('C',  6.00),
    ('D',  4.00),
    ('F',  0.00);

-- 2. Additional instructor & students
INSERT INTO instructors (employee_code, first_name, last_name, email, department_id, designation)
VALUES (
    'EMP002', 'Meera', 'Nair', 'meera@example.com',
    (SELECT department_id FROM departments WHERE department_code = 'ECE'),
    'Associate Professor'
);

INSERT INTO students (roll_number, first_name, last_name, email, department_id, admission_year, status)
VALUES
    ('CS23B002', 'Priya',  'Reddy',  'priya@example.com',  (SELECT department_id FROM departments WHERE department_code = 'CSE'), 2023, 'ACTIVE'),
    ('CS23B003', 'Vikram', 'Singh',  'vikram@example.com', (SELECT department_id FROM departments WHERE department_code = 'CSE'), 2023, 'ACTIVE'),
    ('CS23B004', 'Sneha',  'Patel',  'sneha@example.com',  (SELECT department_id FROM departments WHERE department_code = 'CSE'), 2023, 'ACTIVE'),
    ('EC23B001', 'Karthik','Rao',    'karthik@example.com',(SELECT department_id FROM departments WHERE department_code = 'ECE'), 2023, 'ACTIVE');

-- 3. Additional courses
INSERT INTO courses (course_code, course_name, credits, department_id, description)
VALUES
    ('CS101', 'Programming Fundamentals', 4, (SELECT department_id FROM departments WHERE department_code = 'CSE'), 'Introductory programming in Java/C++'),
    ('CS201', 'Data Structures',          4, (SELECT department_id FROM departments WHERE department_code = 'CSE'), 'Trees, graphs, hashing, and complexity'),
    ('CS302', 'Operating Systems',        3, (SELECT department_id FROM departments WHERE department_code = 'CSE'), 'Processes, threads, scheduling, memory'),
    ('CS401', 'Distributed Systems',      3, (SELECT department_id FROM departments WHERE department_code = 'CSE'), 'Consensus, replication, fault tolerance'),
    ('EC101', 'Digital Logic Design',     3, (SELECT department_id FROM departments WHERE department_code = 'ECE'), 'Boolean algebra and sequential circuits');

-- 4. Prerequisites chain: CS101 -> CS201 -> CS301 -> CS401, and CS302 -> CS401
INSERT INTO course_prerequisites (course_id, prerequisite_course_id, minimum_grade)
VALUES
    ((SELECT course_id FROM courses WHERE course_code = 'CS201'), (SELECT course_id FROM courses WHERE course_code = 'CS101'), 'C'),
    ((SELECT course_id FROM courses WHERE course_code = 'CS301'), (SELECT course_id FROM courses WHERE course_code = 'CS201'), 'C'),
    ((SELECT course_id FROM courses WHERE course_code = 'CS401'), (SELECT course_id FROM courses WHERE course_code = 'CS301'), 'B'),
    ((SELECT course_id FROM courses WHERE course_code = 'CS401'), (SELECT course_id FROM courses WHERE course_code = 'CS302'), 'C');

-- 5. Past closed semester for completed academic history
INSERT INTO semesters (
    academic_year, term, start_date, end_date,
    registration_start, registration_end, drop_deadline, maximum_credits, status
)
VALUES (
    '2025-2026', 'EVEN', '2026-01-10', '2026-05-20',
    '2025-12-15 09:00:00+05:30', '2026-01-20 17:00:00+05:30',
    '2026-02-05 17:00:00+05:30', 24, 'CLOSED'
);

-- Past sections
INSERT INTO course_sections (course_id, semester_id, instructor_id, section_code, capacity, status)
VALUES
    (
        (SELECT course_id FROM courses WHERE course_code = 'CS101'),
        (SELECT semester_id FROM semesters WHERE academic_year = '2025-2026' AND term = 'EVEN'),
        (SELECT instructor_id FROM instructors WHERE employee_code = 'EMP001'),
        'A', 60, 'CLOSED'
    ),
    (
        (SELECT course_id FROM courses WHERE course_code = 'CS201'),
        (SELECT semester_id FROM semesters WHERE academic_year = '2025-2026' AND term = 'EVEN'),
        (SELECT instructor_id FROM instructors WHERE employee_code = 'EMP001'),
        'A', 60, 'CLOSED'
    );

-- Current semester sections (CS302-A is full cap=2 for waitlist demo; CS401-A overlaps CS301-A)
INSERT INTO course_sections (course_id, semester_id, instructor_id, section_code, capacity, status)
VALUES
    (
        (SELECT course_id FROM courses WHERE course_code = 'CS302'),
        (SELECT semester_id FROM semesters WHERE academic_year = '2026-2027' AND term = 'ODD'),
        (SELECT instructor_id FROM instructors WHERE employee_code = 'EMP001'),
        'A', 2, 'OPEN'
    ),
    (
        (SELECT course_id FROM courses WHERE course_code = 'CS401'),
        (SELECT semester_id FROM semesters WHERE academic_year = '2026-2027' AND term = 'ODD'),
        (SELECT instructor_id FROM instructors WHERE employee_code = 'EMP001'),
        'A', 30, 'OPEN'
    ),
    (
        (SELECT course_id FROM courses WHERE course_code = 'EC101'),
        (SELECT semester_id FROM semesters WHERE academic_year = '2026-2027' AND term = 'ODD'),
        (SELECT instructor_id FROM instructors WHERE employee_code = 'EMP002'),
        'A', 40, 'OPEN'
    );

-- Meetings for current sections
INSERT INTO section_meetings (section_id, day_of_week, start_time, end_time, room)
VALUES
    (
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id
         WHERE c.course_code = 'CS302' AND s.academic_year = '2026-2027' AND s.term = 'ODD' AND cs.section_code = 'A'),
        'MON', '11:00', '12:00', 'LH103'
    ),
    (
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id
         WHERE c.course_code = 'CS302' AND s.academic_year = '2026-2027' AND s.term = 'ODD' AND cs.section_code = 'A'),
        'WED', '11:00', '12:00', 'LH103'
    ),
    (
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id
         WHERE c.course_code = 'CS401' AND s.academic_year = '2026-2027' AND s.term = 'ODD' AND cs.section_code = 'A'),
        'MON', '09:30', '10:30', 'LH201'
    ),
    (
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id
         WHERE c.course_code = 'EC101' AND s.academic_year = '2026-2027' AND s.term = 'ODD' AND cs.section_code = 'A'),
        'TUE', '09:00', '10:30', 'EB101'
    );

-- 6. Completed enrollments (academic history)
INSERT INTO enrollments (student_id, section_id, status, final_grade)
VALUES
    -- Rahul passed CS101 (A) and CS201 (B)
    (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B001'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS101' AND s.academic_year = '2025-2026'),
        'COMPLETED', 'A'
    ),
    (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B001'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS201' AND s.academic_year = '2025-2026'),
        'COMPLETED', 'B'
    ),
    -- Priya passed CS101 (A) and CS201 (A)
    (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B002'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS101' AND s.academic_year = '2025-2026'),
        'COMPLETED', 'A'
    ),
    (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B002'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS201' AND s.academic_year = '2025-2026'),
        'COMPLETED', 'A'
    ),
    -- Vikram passed CS101 (B) and CS201 (C)
    (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B003'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS101' AND s.academic_year = '2025-2026'),
        'COMPLETED', 'B'
    ),
    (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B003'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS201' AND s.academic_year = '2025-2026'),
        'COMPLETED', 'C'
    ),
    -- Sneha failed CS201 (F) — ineligible for CS301
    (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B004'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS101' AND s.academic_year = '2025-2026'),
        'COMPLETED', 'C'
    ),
    (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B004'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS201' AND s.academic_year = '2025-2026'),
        'COMPLETED', 'F'
    );

-- 7. Current active & dropped enrollments
INSERT INTO enrollments (student_id, section_id, status, dropped_at)
VALUES
    -- Rahul enrolled in CS301-A and CS302-A
    (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B001'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS301' AND s.academic_year = '2026-2027' AND cs.section_code = 'A'),
        'ENROLLED', NULL
    ),
    (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B001'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS302' AND s.academic_year = '2026-2027' AND cs.section_code = 'A'),
        'ENROLLED', NULL
    ),
    -- Priya enrolled in CS302-A (CS302-A is now FULL: 2/2)
    (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B002'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS302' AND s.academic_year = '2026-2027' AND cs.section_code = 'A'),
        'ENROLLED', NULL
    ),
    -- Karthik enrolled in EC101-A and dropped CS301-B earlier
    (
        (SELECT student_id FROM students WHERE roll_number = 'EC23B001'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'EC101' AND s.academic_year = '2026-2027' AND cs.section_code = 'A'),
        'ENROLLED', NULL
    ),
    (
        (SELECT student_id FROM students WHERE roll_number = 'EC23B001'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS301' AND s.academic_year = '2026-2027' AND cs.section_code = 'B'),
        'DROPPED', '2026-08-05 14:30:00+05:30'
    );

-- 8. Waitlist for full CS302-A (FIFO order: Vikram first, Sneha second)
INSERT INTO waitlist (student_id, section_id, joined_at, status)
VALUES
    (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B003'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS302' AND s.academic_year = '2026-2027' AND cs.section_code = 'A'),
        '2026-08-02 10:00:00+05:30',
        'WAITING'
    ),
    (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B004'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS302' AND s.academic_year = '2026-2027' AND cs.section_code = 'A'),
        '2026-08-02 10:05:00+05:30',
        'WAITING'
    );

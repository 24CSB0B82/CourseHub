-- ==========================================================
-- CourseHub — Phase 2, Group 1 Constraint Verification Tests
-- Each block expects PostgreSQL to reject the invalid operation.
-- If an invalid statement succeeds, the script raises an exception.
-- ==========================================================

-- Test A: Duplicate course_code (UNIQUE violation)
DO $$
BEGIN
    INSERT INTO courses (course_code, course_name, credits, department_id)
    VALUES (
        'CS301',
        'Advanced DBMS',
        3,
        (SELECT department_id FROM departments WHERE department_code = 'CSE')
    );
    RAISE EXCEPTION 'FAIL [Test A]: Duplicate course_code was unexpectedly allowed';
EXCEPTION
    WHEN unique_violation THEN
        RAISE NOTICE 'PASS [Test A]: Duplicate course_code rejected (unique_violation)';
END $$;

-- Test B: Non-existent department_id (FOREIGN KEY violation)
DO $$
BEGIN
    INSERT INTO students (roll_number, first_name, email, department_id, admission_year)
    VALUES ('CS23B002', 'Arun', 'arun@example.com', 999999, 2023);
    RAISE EXCEPTION 'FAIL [Test B]: Invalid department_id was unexpectedly allowed';
EXCEPTION
    WHEN foreign_key_violation THEN
        RAISE NOTICE 'PASS [Test B]: Invalid department_id rejected (foreign_key_violation)';
END $$;

-- Test C: Negative credits (CHECK violation)
DO $$
BEGIN
    INSERT INTO courses (course_code, course_name, credits, department_id)
    VALUES (
        'CS999',
        'Invalid Course',
        -2,
        (SELECT department_id FROM departments WHERE department_code = 'CSE')
    );
    RAISE EXCEPTION 'FAIL [Test C]: Negative credits value was unexpectedly allowed';
EXCEPTION
    WHEN check_violation THEN
        RAISE NOTICE 'PASS [Test C]: Negative credits rejected (check_violation)';
END $$;

-- Test D: Delete referenced department (ON DELETE RESTRICT violation)
DO $$
BEGIN
    DELETE FROM departments WHERE department_code = 'CSE';
    RAISE EXCEPTION 'FAIL [Test D]: Deleting referenced department was unexpectedly allowed';
EXCEPTION
    WHEN foreign_key_violation THEN
        RAISE NOTICE 'PASS [Test D]: Deleting referenced department rejected (foreign_key_violation)';
END $$;

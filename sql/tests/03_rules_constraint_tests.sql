-- ==========================================================
-- CourseHub — Phase 2, Group 3 Constraint Verification Tests
-- ==========================================================

-- Test A: Negative grade_points rejected
DO $$
BEGIN
    INSERT INTO grade_scale (grade, grade_points) VALUES ('Z', -1.00);
    RAISE EXCEPTION 'FAIL [Test A]: Negative grade_points was unexpectedly allowed';
EXCEPTION
    WHEN check_violation THEN
        RAISE NOTICE 'PASS [Test A]: Negative grade_points rejected (check_violation)';
END $$;

-- Test B: Self-prerequisite rejected
DO $$
BEGIN
    INSERT INTO course_prerequisites (course_id, prerequisite_course_id, minimum_grade)
    VALUES (
        (SELECT course_id FROM courses WHERE course_code = 'CS301'),
        (SELECT course_id FROM courses WHERE course_code = 'CS301'),
        'C'
    );
    RAISE EXCEPTION 'FAIL [Test B]: Self-prerequisite was unexpectedly allowed';
EXCEPTION
    WHEN check_violation THEN
        RAISE NOTICE 'PASS [Test B]: Self-prerequisite rejected (check_violation)';
END $$;

-- Test C: Unknown minimum_grade rejected (FK to grade_scale)
DO $$
BEGIN
    INSERT INTO course_prerequisites (course_id, prerequisite_course_id, minimum_grade)
    VALUES (
        (SELECT course_id FROM courses WHERE course_code = 'EC101'),
        (SELECT course_id FROM courses WHERE course_code = 'CS101'),
        'E+'
    );
    RAISE EXCEPTION 'FAIL [Test C]: Invalid minimum_grade was unexpectedly allowed';
EXCEPTION
    WHEN foreign_key_violation THEN
        RAISE NOTICE 'PASS [Test C]: Invalid minimum_grade rejected (foreign_key_violation)';
END $$;

-- Test D: Duplicate (student_id, section_id) enrollment rejected
DO $$
BEGIN
    INSERT INTO enrollments (student_id, section_id, status)
    VALUES (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B001'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS301' AND s.academic_year = '2026-2027' AND cs.section_code = 'A'),
        'ENROLLED'
    );
    RAISE EXCEPTION 'FAIL [Test D]: Duplicate enrollment was unexpectedly allowed';
EXCEPTION
    WHEN unique_violation THEN
        RAISE NOTICE 'PASS [Test D]: Duplicate (student_id, section_id) enrollment rejected (unique_violation)';
END $$;

-- Test E: COMPLETED enrollment without final_grade rejected
DO $$
BEGIN
    INSERT INTO enrollments (student_id, section_id, status, final_grade)
    VALUES (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B003'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'EC101' AND s.academic_year = '2026-2027' AND cs.section_code = 'A'),
        'COMPLETED',
        NULL
    );
    RAISE EXCEPTION 'FAIL [Test E]: COMPLETED enrollment without grade was unexpectedly allowed';
EXCEPTION
    WHEN check_violation THEN
        RAISE NOTICE 'PASS [Test E]: COMPLETED without final_grade rejected (check_violation)';
END $$;

-- Test F: ENROLLED record with final_grade rejected
DO $$
BEGIN
    INSERT INTO enrollments (student_id, section_id, status, final_grade)
    VALUES (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B003'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'EC101' AND s.academic_year = '2026-2027' AND cs.section_code = 'A'),
        'ENROLLED',
        'A'
    );
    RAISE EXCEPTION 'FAIL [Test F]: ENROLLED record with grade was unexpectedly allowed';
EXCEPTION
    WHEN check_violation THEN
        RAISE NOTICE 'PASS [Test F]: ENROLLED with final_grade rejected (check_violation)';
END $$;

-- Test G: DROPPED enrollment without dropped_at rejected
DO $$
BEGIN
    INSERT INTO enrollments (student_id, section_id, status, dropped_at)
    VALUES (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B003'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'EC101' AND s.academic_year = '2026-2027' AND cs.section_code = 'A'),
        'DROPPED',
        NULL
    );
    RAISE EXCEPTION 'FAIL [Test G]: DROPPED without dropped_at was unexpectedly allowed';
EXCEPTION
    WHEN check_violation THEN
        RAISE NOTICE 'PASS [Test G]: DROPPED without dropped_at rejected (check_violation)';
END $$;

-- Test H: Duplicate waitlist entry rejected
DO $$
BEGIN
    INSERT INTO waitlist (student_id, section_id, status)
    VALUES (
        (SELECT student_id FROM students WHERE roll_number = 'CS23B003'),
        (SELECT cs.section_id FROM course_sections cs JOIN courses c ON cs.course_id = c.course_id JOIN semesters s ON cs.semester_id = s.semester_id WHERE c.course_code = 'CS302' AND s.academic_year = '2026-2027' AND cs.section_code = 'A'),
        'WAITING'
    );
    RAISE EXCEPTION 'FAIL [Test H]: Duplicate waitlist entry was unexpectedly allowed';
EXCEPTION
    WHEN unique_violation THEN
        RAISE NOTICE 'PASS [Test H]: Duplicate (student_id, section_id) waitlist rejected (unique_violation)';
END $$;

-- Test I: Deleting student with enrollments rejected (ON DELETE RESTRICT)
DO $$
BEGIN
    DELETE FROM students WHERE roll_number = 'CS23B001';
    RAISE EXCEPTION 'FAIL [Test I]: Deleting student with enrollments was unexpectedly allowed';
EXCEPTION
    WHEN foreign_key_violation THEN
        RAISE NOTICE 'PASS [Test I]: Deleting student with enrollments rejected (foreign_key_violation)';
END $$;

-- Test J: Deleting grade referenced by enrollments/prerequisites rejected
DO $$
BEGIN
    DELETE FROM grade_scale WHERE grade = 'A';
    RAISE EXCEPTION 'FAIL [Test J]: Deleting referenced grade was unexpectedly allowed';
EXCEPTION
    WHEN foreign_key_violation THEN
        RAISE NOTICE 'PASS [Test J]: Deleting referenced grade rejected (foreign_key_violation)';
END $$;

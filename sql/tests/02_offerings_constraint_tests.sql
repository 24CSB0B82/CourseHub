-- ==========================================================
-- CourseHub — Phase 2, Group 2 Constraint Verification Tests
-- ==========================================================

-- Test A: Duplicate (academic_year, term) in semesters
DO $$
BEGIN
    INSERT INTO semesters (
        academic_year, term, start_date, end_date,
        registration_start, registration_end, drop_deadline, maximum_credits
    )
    VALUES (
        '2026-2027', 'ODD', '2026-08-01', '2026-12-15',
        '2026-07-01 09:00:00+05:30', '2026-08-10 17:00:00+05:30',
        '2026-08-25 17:00:00+05:30', 24
    );
    RAISE EXCEPTION 'FAIL [Test A]: Duplicate semester was unexpectedly allowed';
EXCEPTION
    WHEN unique_violation THEN
        RAISE NOTICE 'PASS [Test A]: Duplicate (academic_year, term) rejected (unique_violation)';
END $$;

-- Test B: Invalid semester date range (start_date >= end_date)
DO $$
BEGIN
    INSERT INTO semesters (
        academic_year, term, start_date, end_date,
        registration_start, registration_end, drop_deadline, maximum_credits
    )
    VALUES (
        '2026-2027', 'EVEN', '2027-05-01', '2027-01-01',
        '2026-12-01 09:00:00+05:30', '2027-01-10 17:00:00+05:30',
        '2027-01-25 17:00:00+05:30', 24
    );
    RAISE EXCEPTION 'FAIL [Test B]: Invalid semester date range was unexpectedly allowed';
EXCEPTION
    WHEN check_violation THEN
        RAISE NOTICE 'PASS [Test B]: start_date >= end_date rejected (check_violation)';
END $$;

-- Test C: Invalid registration window (registration_start >= registration_end)
DO $$
BEGIN
    INSERT INTO semesters (
        academic_year, term, start_date, end_date,
        registration_start, registration_end, drop_deadline, maximum_credits
    )
    VALUES (
        '2026-2027', 'SUMMER', '2027-05-15', '2027-07-15',
        '2027-05-20 09:00:00+05:30', '2027-05-10 17:00:00+05:30',
        '2027-05-25 17:00:00+05:30', 12
    );
    RAISE EXCEPTION 'FAIL [Test C]: Invalid registration window was unexpectedly allowed';
EXCEPTION
    WHEN check_violation THEN
        RAISE NOTICE 'PASS [Test C]: registration_start >= registration_end rejected (check_violation)';
END $$;

-- Test D: Duplicate (course_id, semester_id, section_code)
DO $$
BEGIN
    INSERT INTO course_sections (course_id, semester_id, instructor_id, section_code, capacity)
    VALUES (
        (SELECT course_id FROM courses WHERE course_code = 'CS301'),
        (SELECT semester_id FROM semesters WHERE academic_year = '2026-2027' AND term = 'ODD'),
        (SELECT instructor_id FROM instructors WHERE employee_code = 'EMP001'),
        'A',
        50
    );
    RAISE EXCEPTION 'FAIL [Test D]: Duplicate section offering was unexpectedly allowed';
EXCEPTION
    WHEN unique_violation THEN
        RAISE NOTICE 'PASS [Test D]: Duplicate (course_id, semester_id, section_code) rejected (unique_violation)';
END $$;

-- Test E: Non-positive section capacity
DO $$
BEGIN
    INSERT INTO course_sections (course_id, semester_id, instructor_id, section_code, capacity)
    VALUES (
        (SELECT course_id FROM courses WHERE course_code = 'CS301'),
        (SELECT semester_id FROM semesters WHERE academic_year = '2026-2027' AND term = 'ODD'),
        (SELECT instructor_id FROM instructors WHERE employee_code = 'EMP001'),
        'Z',
        0
    );
    RAISE EXCEPTION 'FAIL [Test E]: Zero capacity was unexpectedly allowed';
EXCEPTION
    WHEN check_violation THEN
        RAISE NOTICE 'PASS [Test E]: Zero capacity rejected (check_violation)';
END $$;

-- Test F: Invalid day_of_week
DO $$
BEGIN
    INSERT INTO section_meetings (section_id, day_of_week, start_time, end_time, room)
    VALUES (
        (SELECT section_id FROM course_sections WHERE section_code = 'A' LIMIT 1),
        'MONDAY',
        '14:00',
        '15:00',
        'LH103'
    );
    RAISE EXCEPTION 'FAIL [Test F]: Invalid day_of_week was unexpectedly allowed';
EXCEPTION
    WHEN check_violation THEN
        RAISE NOTICE 'PASS [Test F]: Invalid day_of_week rejected (check_violation)';
END $$;

-- Test G: Meeting start_time >= end_time
DO $$
BEGIN
    INSERT INTO section_meetings (section_id, day_of_week, start_time, end_time, room)
    VALUES (
        (SELECT section_id FROM course_sections WHERE section_code = 'A' LIMIT 1),
        'TUE',
        '11:00',
        '10:00',
        'LH103'
    );
    RAISE EXCEPTION 'FAIL [Test G]: Invalid meeting time range was unexpectedly allowed';
EXCEPTION
    WHEN check_violation THEN
        RAISE NOTICE 'PASS [Test G]: start_time >= end_time rejected (check_violation)';
END $$;

-- Test H: Delete referenced course (ON DELETE RESTRICT)
DO $$
BEGIN
    DELETE FROM courses WHERE course_code = 'CS301';
    RAISE EXCEPTION 'FAIL [Test H]: Deleting referenced course was unexpectedly allowed';
EXCEPTION
    WHEN foreign_key_violation THEN
        RAISE NOTICE 'PASS [Test H]: Deleting referenced course rejected (foreign_key_violation)';
END $$;

-- Test I: Deleting a temporary section cascades to its section_meetings
DO $$
DECLARE
    v_temp_section_id BIGINT;
    v_meeting_count   INTEGER;
BEGIN
    INSERT INTO course_sections (course_id, semester_id, instructor_id, section_code, capacity)
    VALUES (
        (SELECT course_id FROM courses WHERE course_code = 'CS301'),
        (SELECT semester_id FROM semesters WHERE academic_year = '2026-2027' AND term = 'ODD'),
        (SELECT instructor_id FROM instructors WHERE employee_code = 'EMP001'),
        'TMP',
        10
    )
    RETURNING section_id INTO v_temp_section_id;

    INSERT INTO section_meetings (section_id, day_of_week, start_time, end_time, room)
    VALUES (v_temp_section_id, 'SAT', '10:00', '11:00', 'LH999');

    DELETE FROM course_sections WHERE section_id = v_temp_section_id;

    SELECT COUNT(*) INTO v_meeting_count
    FROM section_meetings
    WHERE section_id = v_temp_section_id;

    IF v_meeting_count = 0 THEN
        RAISE NOTICE 'PASS [Test I]: ON DELETE CASCADE removed dependent section_meetings';
    ELSE
        RAISE EXCEPTION 'FAIL [Test I]: Dependent section_meetings remained after section delete';
    END IF;
END $$;

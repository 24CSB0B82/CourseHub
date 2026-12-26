-- ==========================================================
-- CourseHub — Phase 2, Group 2 Sample Data
-- ==========================================================

INSERT INTO semesters (
    academic_year,
    term,
    start_date,
    end_date,
    registration_start,
    registration_end,
    drop_deadline,
    maximum_credits,
    status
)
VALUES (
    '2026-2027',
    'ODD',
    '2026-08-01',
    '2026-12-15',
    '2026-07-01 09:00:00+05:30',
    '2026-08-10 17:00:00+05:30',
    '2026-08-25 17:00:00+05:30',
    24,
    'OPEN'
);

-- Two sections of CS301 in 2026-2027 ODD
INSERT INTO course_sections (
    course_id,
    semester_id,
    instructor_id,
    section_code,
    capacity,
    status
)
VALUES
    (
        (SELECT course_id FROM courses WHERE course_code = 'CS301'),
        (SELECT semester_id FROM semesters WHERE academic_year = '2026-2027' AND term = 'ODD'),
        (SELECT instructor_id FROM instructors WHERE employee_code = 'EMP001'),
        'A',
        60,
        'OPEN'
    ),
    (
        (SELECT course_id FROM courses WHERE course_code = 'CS301'),
        (SELECT semester_id FROM semesters WHERE academic_year = '2026-2027' AND term = 'ODD'),
        (SELECT instructor_id FROM instructors WHERE employee_code = 'EMP001'),
        'B',
        40,
        'OPEN'
    );

-- Meetings for Section A (MON/WED/FRI 09:00-10:00)
INSERT INTO section_meetings (section_id, day_of_week, start_time, end_time, room)
SELECT cs.section_id, m.day_of_week, m.start_time::TIME, m.end_time::TIME, m.room
FROM course_sections cs
JOIN courses c ON cs.course_id = c.course_id
JOIN semesters s ON cs.semester_id = s.semester_id
CROSS JOIN (
    VALUES
        ('MON', '09:00', '10:00', 'LH101'),
        ('WED', '09:00', '10:00', 'LH101'),
        ('FRI', '09:00', '10:00', 'LH101')
) AS m(day_of_week, start_time, end_time, room)
WHERE c.course_code = 'CS301'
  AND s.academic_year = '2026-2027'
  AND s.term = 'ODD'
  AND cs.section_code = 'A';

-- Meetings for Section B (TUE/THU 11:00-12:30)
INSERT INTO section_meetings (section_id, day_of_week, start_time, end_time, room)
SELECT cs.section_id, m.day_of_week, m.start_time::TIME, m.end_time::TIME, m.room
FROM course_sections cs
JOIN courses c ON cs.course_id = c.course_id
JOIN semesters s ON cs.semester_id = s.semester_id
CROSS JOIN (
    VALUES
        ('TUE', '11:00', '12:30', 'LH102'),
        ('THU', '11:00', '12:30', 'LH102')
) AS m(day_of_week, start_time, end_time, room)
WHERE c.course_code = 'CS301'
  AND s.academic_year = '2026-2027'
  AND s.term = 'ODD'
  AND cs.section_code = 'B';

-- ==========================================================
-- CourseHub — Phase 7: Self-Contained EXPLAIN ANALYZE Benchmark
-- Inserts synthetic bulk rows inside a transaction, measures
-- query plans BEFORE and AFTER B-tree indexes, then rolls back
-- so the seeded database remains clean.
-- ==========================================================

\timing off
BEGIN;

-- Create a temporary benchmark semester & 10 sections
INSERT INTO semesters (
    academic_year, term, start_date, end_date,
    registration_start, registration_end, drop_deadline, maximum_credits, status
)
VALUES (
    '2099-2100', 'ODD', '2099-08-01', '2099-12-15',
    '2099-07-01 09:00:00+05:30', '2099-08-10 17:00:00+05:30',
    '2099-08-25 17:00:00+05:30', 24, 'OPEN'
);

-- Bulk insert 5,000 students
INSERT INTO students (roll_number, first_name, email, department_id, admission_year, status)
SELECT
    'BM' || LPAD(g::TEXT, 6, '0'),
    'BenchUser',
    'bm' || g || '@bench.local',
    (SELECT department_id FROM departments WHERE department_code = 'CSE'),
    2024,
    'ACTIVE'
FROM generate_series(1, 5000) AS g;

-- Bulk insert 20 courses and 20 sections in 2099-2100 ODD
INSERT INTO courses (course_code, course_name, credits, department_id)
SELECT
    'BM' || LPAD(g::TEXT, 3, '0'),
    'Benchmark Course ' || g,
    3,
    (SELECT department_id FROM departments WHERE department_code = 'CSE')
FROM generate_series(1, 20) AS g;

INSERT INTO course_sections (course_id, semester_id, instructor_id, section_code, capacity, status)
SELECT
    c.course_id,
    (SELECT semester_id FROM semesters WHERE academic_year = '2099-2100' AND term = 'ODD'),
    (SELECT instructor_id FROM instructors WHERE employee_code = 'EMP001'),
    'A',
    5000,
    'OPEN'
FROM courses c
WHERE c.course_code LIKE 'BM%';

-- Bulk insert 50,000 enrollments (2,500 per section across 20 sections)
-- Mix of ENROLLED (60%), COMPLETED (25%), DROPPED (15%)
INSERT INTO enrollments (student_id, section_id, status, final_grade, dropped_at)
SELECT
    s.student_id,
    cs.section_id,
    CASE
        WHEN (s.rn + cs.sn) % 20 < 12 THEN 'ENROLLED'
        WHEN (s.rn + cs.sn) % 20 < 17 THEN 'COMPLETED'
        ELSE 'DROPPED'
    END,
    CASE
        WHEN (s.rn + cs.sn) % 20 >= 12 AND (s.rn + cs.sn) % 20 < 17 THEN 'B'
        ELSE NULL
    END,
    CASE
        WHEN (s.rn + cs.sn) % 20 >= 17 THEN CURRENT_TIMESTAMP
        ELSE NULL
    END
FROM (
    SELECT student_id, ROW_NUMBER() OVER (ORDER BY student_id) AS rn
    FROM students
    WHERE roll_number LIKE 'BM%'
    LIMIT 2500
) s
CROSS JOIN (
    SELECT cs.section_id, ROW_NUMBER() OVER (ORDER BY cs.section_id) AS sn
    FROM course_sections cs
    JOIN courses c ON cs.course_id = c.course_id
    WHERE c.course_code LIKE 'BM%'
) cs;

-- Bulk insert 5,000 waitlist rows (250 per section)
INSERT INTO waitlist (student_id, section_id, joined_at, status)
SELECT
    s.student_id,
    cs.section_id,
    TIMESTAMPTZ '2099-08-02 09:00:00+05:30' + (s.rn || ' seconds')::INTERVAL,
    CASE WHEN s.rn % 5 = 0 THEN 'SKIPPED' ELSE 'WAITING' END
FROM (
    SELECT student_id, ROW_NUMBER() OVER (ORDER BY student_id) AS rn
    FROM students
    WHERE roll_number LIKE 'BM%'
    OFFSET 2500 LIMIT 250
) s
CROSS JOIN (
    SELECT cs.section_id
    FROM course_sections cs
    JOIN courses c ON cs.course_id = c.course_id
    WHERE c.course_code LIKE 'BM%'
) cs;

ANALYZE students, courses, course_sections, enrollments, waitlist;

-- Pick deterministic target IDs
SELECT cs.section_id AS target_section_id
FROM course_sections cs
JOIN courses c ON cs.course_id = c.course_id
WHERE c.course_code = 'BM001' \gset

SELECT student_id AS target_student_id
FROM students
WHERE roll_number = 'BM000010' \gset

\echo '=== BEFORE INDEXES: Q1 Active enrollment count for one section ==='
EXPLAIN ANALYZE
SELECT COUNT(*)
FROM enrollments
WHERE section_id = :target_section_id
  AND status = 'ENROLLED';

\echo '=== BEFORE INDEXES: Q2 Active enrollments for one student ==='
EXPLAIN ANALYZE
SELECT section_id
FROM enrollments
WHERE student_id = :target_student_id
  AND status = 'ENROLLED';

\echo '=== BEFORE INDEXES: Q3 FIFO waitlist candidates for one section ==='
EXPLAIN ANALYZE
SELECT waitlist_id, student_id, joined_at
FROM waitlist
WHERE section_id = :target_section_id
  AND status = 'WAITING'
ORDER BY joined_at, waitlist_id
LIMIT 10;

-- Now create the Phase 7 B-tree indexes inside the same transaction
\i /sql/schema/04_indexes.sql
ANALYZE students, courses, course_sections, enrollments, waitlist;

\echo '=== AFTER INDEXES: Q1 Active enrollment count for one section ==='
EXPLAIN ANALYZE
SELECT COUNT(*)
FROM enrollments
WHERE section_id = :target_section_id
  AND status = 'ENROLLED';

\echo '=== AFTER INDEXES: Q2 Active enrollments for one student ==='
EXPLAIN ANALYZE
SELECT section_id
FROM enrollments
WHERE student_id = :target_student_id
  AND status = 'ENROLLED';

\echo '=== AFTER INDEXES: Q3 FIFO waitlist candidates for one section ==='
EXPLAIN ANALYZE
SELECT waitlist_id, student_id, joined_at
FROM waitlist
WHERE section_id = :target_section_id
  AND status = 'WAITING'
ORDER BY joined_at, waitlist_id
LIMIT 10;

ROLLBACK;

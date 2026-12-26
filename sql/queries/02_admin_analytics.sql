-- ==========================================================
-- CourseHub — Phase 3: Admin Analytics & Advanced SQL Queries
-- Demonstrates CTEs, window functions (ROW_NUMBER, DENSE_RANK),
-- FILTER aggregations, and recursive graph traversal (WITH RECURSIVE).
-- ==========================================================

-- A1. Section fill-rate and waitlist pressure report
SELECT
    c.course_code,
    cs.section_code,
    cs.capacity,
    COUNT(DISTINCT e.enrollment_id) FILTER (WHERE e.status = 'ENROLLED') AS enrolled,
    COUNT(DISTINCT w.waitlist_id)   FILTER (WHERE w.status = 'WAITING')  AS waitlisted,
    ROUND(
        100.0 * COUNT(DISTINCT e.enrollment_id) FILTER (WHERE e.status = 'ENROLLED')
        / cs.capacity,
        1
    ) AS fill_rate_pct
FROM course_sections cs
JOIN courses c   ON cs.course_id = c.course_id
JOIN semesters s ON cs.semester_id = s.semester_id
LEFT JOIN enrollments e ON e.section_id = cs.section_id
LEFT JOIN waitlist w    ON w.section_id = cs.section_id
WHERE s.academic_year = '2026-2027'
  AND s.term = 'ODD'
GROUP BY c.course_code, cs.section_code, cs.capacity
ORDER BY fill_rate_pct DESC, waitlisted DESC, c.course_code;

-- A2. Department enrollment summary (active enrollments & distinct students)
WITH current_sections AS (
    SELECT cs.section_id, cs.course_id
    FROM course_sections cs
    JOIN semesters s ON cs.semester_id = s.semester_id
    WHERE s.academic_year = '2026-2027'
      AND s.term = 'ODD'
)
SELECT
    d.department_code,
    d.department_name,
    COUNT(DISTINCT cs.course_id) AS courses_offered,
    COUNT(DISTINCT e.enrollment_id) FILTER (WHERE e.status = 'ENROLLED') AS active_enrollments,
    COUNT(DISTINCT e.student_id)    FILTER (WHERE e.status = 'ENROLLED') AS distinct_students
FROM departments d
LEFT JOIN courses c           ON c.department_id = d.department_id
LEFT JOIN current_sections cs ON cs.course_id = c.course_id
LEFT JOIN enrollments e       ON e.section_id = cs.section_id
GROUP BY d.department_code, d.department_name
ORDER BY active_enrollments DESC, d.department_code;

-- A3. Instructor workload report (sections & enrolled students in current semester)
WITH current_sections AS (
    SELECT cs.section_id, cs.instructor_id
    FROM course_sections cs
    JOIN semesters s ON cs.semester_id = s.semester_id
    WHERE s.academic_year = '2026-2027'
      AND s.term = 'ODD'
)
SELECT
    i.employee_code,
    i.first_name || ' ' || COALESCE(i.last_name, '') AS instructor_name,
    d.department_code,
    COUNT(DISTINCT cs.section_id) AS sections_assigned,
    COUNT(DISTINCT e.enrollment_id) FILTER (WHERE e.status = 'ENROLLED') AS total_students
FROM instructors i
JOIN departments d            ON i.department_id = d.department_id
LEFT JOIN current_sections cs ON cs.instructor_id = i.instructor_id
LEFT JOIN enrollments e       ON e.section_id = cs.section_id
GROUP BY i.employee_code, i.first_name, i.last_name, d.department_code
ORDER BY total_students DESC, sections_assigned DESC;

-- A4. Course demand ranking (enrolled + waiting) using DENSE_RANK()
WITH demand AS (
    SELECT
        c.course_code,
        c.course_name,
        COUNT(DISTINCT e.enrollment_id) FILTER (WHERE e.status = 'ENROLLED') AS enrolled,
        COUNT(DISTINCT w.waitlist_id)   FILTER (WHERE w.status = 'WAITING')  AS waitlisted
    FROM courses c
    JOIN course_sections cs ON cs.course_id = c.course_id
    JOIN semesters s        ON cs.semester_id = s.semester_id
    LEFT JOIN enrollments e ON e.section_id = cs.section_id
    LEFT JOIN waitlist w    ON w.section_id = cs.section_id
    WHERE s.academic_year = '2026-2027'
      AND s.term = 'ODD'
    GROUP BY c.course_code, c.course_name
)
SELECT
    DENSE_RANK() OVER (ORDER BY (enrolled + waitlisted) DESC) AS demand_rank,
    course_code,
    course_name,
    enrolled,
    waitlisted,
    (enrolled + waitlisted) AS total_demand
FROM demand
ORDER BY demand_rank, course_code;

-- A5. Dynamic FIFO waitlist queue positions using ROW_NUMBER() (no mutable column)
SELECT
    c.course_code,
    cs.section_code,
    ROW_NUMBER() OVER (
        PARTITION BY w.section_id
        ORDER BY w.joined_at, w.waitlist_id
    ) AS fifo_position,
    st.roll_number,
    st.first_name,
    w.joined_at,
    w.status
FROM waitlist w
JOIN students st        ON w.student_id = st.student_id
JOIN course_sections cs ON w.section_id = cs.section_id
JOIN courses c          ON cs.course_id = c.course_id
WHERE w.status = 'WAITING'
ORDER BY c.course_code, cs.section_code, fifo_position;

-- A6. Full recursive prerequisite chain for CS401 using WITH RECURSIVE
WITH RECURSIVE prereq_tree AS (
    SELECT
        cp.course_id,
        cp.prerequisite_course_id,
        cp.minimum_grade,
        1 AS depth,
        ARRAY[cp.course_id, cp.prerequisite_course_id] AS path
    FROM course_prerequisites cp
    JOIN courses c ON cp.course_id = c.course_id
    WHERE c.course_code = 'CS401'

    UNION ALL

    SELECT
        pt.course_id,
        cp.prerequisite_course_id,
        cp.minimum_grade,
        pt.depth + 1,
        pt.path || cp.prerequisite_course_id
    FROM prereq_tree pt
    JOIN course_prerequisites cp ON pt.prerequisite_course_id = cp.course_id
    WHERE NOT (cp.prerequisite_course_id = ANY(pt.path))
)
SELECT
    pt.depth,
    req_c.course_code AS prerequisite_code,
    req_c.course_name AS prerequisite_name,
    pt.minimum_grade
FROM prereq_tree pt
JOIN courses req_c ON pt.prerequisite_course_id = req_c.course_id
ORDER BY pt.depth, req_c.course_code;

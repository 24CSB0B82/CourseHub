-- ==========================================================
-- CourseHub — Phase 3: Student & Registration SQL Queries
-- Demonstrates JOINs, aggregations, NOT EXISTS, numeric grade
-- comparisons, chronological ordering, and conflict detection.
-- ==========================================================

-- Q1. Available sections in the open 2026-2027 ODD semester with live seat counts
SELECT
    c.course_code,
    c.course_name,
    c.credits,
    cs.section_code,
    i.first_name || ' ' || COALESCE(i.last_name, '') AS instructor,
    cs.capacity,
    COUNT(DISTINCT e.enrollment_id) FILTER (WHERE e.status = 'ENROLLED') AS enrolled_count,
    cs.capacity - COUNT(DISTINCT e.enrollment_id) FILTER (WHERE e.status = 'ENROLLED') AS available_seats,
    COUNT(DISTINCT w.waitlist_id) FILTER (WHERE w.status = 'WAITING') AS waiting_count
FROM course_sections cs
JOIN courses c     ON cs.course_id = c.course_id
JOIN semesters s   ON cs.semester_id = s.semester_id
JOIN instructors i ON cs.instructor_id = i.instructor_id
LEFT JOIN enrollments e ON e.section_id = cs.section_id
LEFT JOIN waitlist w    ON w.section_id = cs.section_id
WHERE s.academic_year = '2026-2027'
  AND s.term = 'ODD'
  AND cs.status = 'OPEN'
GROUP BY c.course_code, c.course_name, c.credits, cs.section_code, i.first_name, i.last_name, cs.capacity
ORDER BY c.course_code, cs.section_code;

-- Q2. Chronological weekly timetable for student CS23B001 (fixes alphabetical day sorting)
SELECT
    st.roll_number,
    c.course_code,
    cs.section_code,
    sm.day_of_week,
    sm.start_time,
    sm.end_time,
    sm.room
FROM enrollments e
JOIN students st        ON e.student_id = st.student_id
JOIN course_sections cs ON e.section_id = cs.section_id
JOIN courses c          ON cs.course_id = c.course_id
JOIN semesters s        ON cs.semester_id = s.semester_id
JOIN section_meetings sm ON cs.section_id = sm.section_id
WHERE st.roll_number = 'CS23B001'
  AND s.academic_year = '2026-2027'
  AND s.term = 'ODD'
  AND e.status = 'ENROLLED'
ORDER BY
    array_position(ARRAY['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'], sm.day_of_week),
    sm.start_time;

-- Q3. Academic transcript and weighted GPA for student CS23B001
WITH completed AS (
    SELECT
        st.roll_number,
        s.academic_year,
        s.term,
        c.course_code,
        c.course_name,
        c.credits,
        e.final_grade,
        gs.grade_points
    FROM enrollments e
    JOIN students st        ON e.student_id = st.student_id
    JOIN course_sections cs ON e.section_id = cs.section_id
    JOIN courses c          ON cs.course_id = c.course_id
    JOIN semesters s        ON cs.semester_id = s.semester_id
    JOIN grade_scale gs     ON e.final_grade = gs.grade
    WHERE st.roll_number = 'CS23B001'
      AND e.status = 'COMPLETED'
)
SELECT
    roll_number,
    academic_year,
    term,
    course_code,
    credits,
    final_grade,
    grade_points,
    ROUND(
        SUM(credits * grade_points) OVER (PARTITION BY roll_number)
        / NULLIF(SUM(credits) OVER (PARTITION BY roll_number), 0),
        2
    ) AS cumulative_gpa
FROM completed
ORDER BY academic_year, term, course_code;

-- Q4. Missing prerequisites check for a student and target course
-- Example: Sneha (CS23B004, failed CS201 with F) trying to take CS301
SELECT
    req_c.course_code AS missing_prerequisite,
    cp.minimum_grade  AS required_grade,
    min_gs.grade_points AS required_points,
    COALESCE(best.best_points, 0.00) AS student_best_points
FROM course_prerequisites cp
JOIN courses target_c ON cp.course_id = target_c.course_id
JOIN courses req_c    ON cp.prerequisite_course_id = req_c.course_id
JOIN grade_scale min_gs ON cp.minimum_grade = min_gs.grade
LEFT JOIN (
    SELECT
        cs.course_id,
        MAX(gs.grade_points) AS best_points
    FROM enrollments e
    JOIN students st        ON e.student_id = st.student_id
    JOIN course_sections cs ON e.section_id = cs.section_id
    JOIN grade_scale gs     ON e.final_grade = gs.grade
    WHERE st.roll_number = 'CS23B004'
      AND e.status = 'COMPLETED'
    GROUP BY cs.course_id
) best ON best.course_id = cp.prerequisite_course_id
WHERE target_c.course_code = 'CS301'
  AND COALESCE(best.best_points, -1) < min_gs.grade_points;

-- Q5. Timetable conflict detection: target CS401-A against CS23B001's current enrollments
-- Overlap rule: existing.start_time < target.end_time AND target.start_time < existing.end_time
SELECT
    existing_c.course_code AS conflicting_course,
    existing_cs.section_code AS conflicting_section,
    em.day_of_week,
    em.start_time AS existing_start,
    em.end_time   AS existing_end,
    tm.start_time AS target_start,
    tm.end_time   AS target_end
FROM enrollments e
JOIN students st             ON e.student_id = st.student_id
JOIN course_sections existing_cs ON e.section_id = existing_cs.section_id
JOIN courses existing_c      ON existing_cs.course_id = existing_c.course_id
JOIN section_meetings em     ON existing_cs.section_id = em.section_id
JOIN course_sections target_cs ON target_cs.section_id = (
    SELECT cs.section_id
    FROM course_sections cs
    JOIN courses c ON cs.course_id = c.course_id
    JOIN semesters s ON cs.semester_id = s.semester_id
    WHERE c.course_code = 'CS401'
      AND s.academic_year = '2026-2027'
      AND s.term = 'ODD'
      AND cs.section_code = 'A'
)
JOIN section_meetings tm
    ON tm.section_id = target_cs.section_id
   AND tm.day_of_week = em.day_of_week
   AND em.start_time < tm.end_time
   AND tm.start_time < em.end_time
WHERE st.roll_number = 'CS23B001'
  AND e.status = 'ENROLLED'
  AND existing_cs.semester_id = target_cs.semester_id;

# CourseHub — Phase 1: Requirements & Database Design

- **Status:** Approved
- **Primary Focus:** Relational database design, SQL, transactions, concurrency control, indexing, query optimization
- **Tech Stack:** Java 17+, JDBC, PostgreSQL 16, Maven (optional React frontend)

## 1. User Roles

| Role | Responsibilities |
|---|---|
| **Student** | Browse sections, check prerequisites, enroll/drop, join waitlist, view timetable & academic history |
| **Administrator** | Manage departments, students, instructors, courses, semesters, sections, capacities, assignments, analytics |
| **Instructor** | View assigned sections, enrolled students, schedules, and basic section statistics |

## 2. Core Business Rules

- Only `ACTIVE` students can enroll; courses/sections must be open and within the semester registration window.
- Drops are allowed before `drop_deadline` and preserve the row (`status = 'DROPPED'`), never deleting academic history.
- Course retakes across semesters are allowed, but simultaneous enrollment in two sections of the same course in the same semester is rejected.
- No separate `student_course_history` table initially: durable `enrollments` rows with `status` (`ENROLLED`, `COMPLETED`, `DROPPED`, `WITHDRAWN`) and `final_grade` act as the single source of truth.
- Prerequisites require meeting `minimum_grade` compared numerically via `grade_scale.grade_points` (never alphabetically).
- Waitlist is FIFO ordered by `(joined_at, waitlist_id)` with no mutable `queue_position` column. On drop, eligible candidates are promoted transactionally (ineligible ones marked `SKIPPED`).
- Seat allocation, credit limits, duplicate course checks, enrollment/waitlist overlap, and timetable conflict checks must run inside transactions with row-level locking (`SELECT ... FOR UPDATE`).

## 3. Physical Schema Overview (11 Tables)

| Group | Table | Primary Key | Natural / Candidate Keys |
|---|---|---|---|
| 1 — Master | `departments` | `department_id` | `department_code` |
| 1 — Master | `students` | `student_id` | `roll_number`, `email` |
| 1 — Master | `instructors` | `instructor_id` | `employee_code`, `email` |
| 1 — Master | `courses` | `course_id` | `course_code` |
| 2 — Offerings | `semesters` | `semester_id` | `(academic_year, term)` |
| 2 — Offerings | `course_sections` | `section_id` | `(course_id, semester_id, section_code)` |
| 2 — Offerings | `section_meetings` | `meeting_id` | `(section_id, day_of_week, start_time)` *(optional)* |
| 3 — Rules & Reg | `grade_scale` | `grade` | — |
| 3 — Rules & Reg | `course_prerequisites` | `(course_id, prerequisite_course_id)` | — |
| 3 — Rules & Reg | `enrollments` | `enrollment_id` | `(student_id, section_id)` |
| 3 — Rules & Reg | `waitlist` | `waitlist_id` | `(student_id, section_id)` |

*Optional future addition:* `enrollment_events` for audit trail; `rooms` table for room capacity management.

## 4. Conceptual ER Diagram

```mermaid
erDiagram
    DEPARTMENTS ||--o{ STUDENTS : has
    DEPARTMENTS ||--o{ INSTRUCTORS : employs
    DEPARTMENTS ||--o{ COURSES : owns
    COURSES ||--o{ COURSE_SECTIONS : offered_as
    SEMESTERS ||--o{ COURSE_SECTIONS : contains
    INSTRUCTORS ||--o{ COURSE_SECTIONS : teaches
    COURSE_SECTIONS ||--o{ SECTION_MEETINGS : scheduled_at
    COURSES ||--o{ COURSE_PREREQUISITES : requires
    COURSES ||--o{ COURSE_PREREQUISITES : prerequisite
    STUDENTS ||--o{ ENROLLMENTS : makes
    COURSE_SECTIONS ||--o{ ENROLLMENTS : receives
    STUDENTS ||--o{ WAITLIST : joins
    COURSE_SECTIONS ||--o{ WAITLIST : has
    GRADE_SCALE ||--o{ ENROLLMENTS : grades
    GRADE_SCALE ||--o{ COURSE_PREREQUISITES : minimum
```

## 5. Normalization Summary (1NF → 3NF)

- **1NF:** Atomic columns, no repeating groups (e.g., `section_meetings` instead of `monday_time`, `tuesday_time`, ...).
- **2NF:** Every non-prime attribute depends on the whole candidate key (no partial dependencies).
- **3NF:** No transitive dependencies of non-key attributes on candidate keys (e.g., `department_name` lives in `departments`, not `students`, preventing update/insert/delete anomalies).
- Most tables also satisfy **BCNF** under the stated functional dependencies.

## 6. Referential Deletion Policies

- `RESTRICT` on all academic & master relationships (`departments`, `courses`, `semesters`, `instructors`, `students`, `course_sections` → `enrollments`, `course_prerequisites`). Prefer soft status transitions (`INACTIVE`, `CANCELLED`, `GRADUATED`).
- `CASCADE` only on `section_meetings.section_id → course_sections.section_id` because meetings are dependent schedule rows.

## 7. Concurrency & Transaction Rules (Enforced in Phase 6)

1. Lock the student row (`SELECT student_id FROM students WHERE student_id = ? FOR UPDATE`) to serialize concurrent credit-limit, duplicate-course, timetable-conflict, and overlap checks for the same student.
2. Lock the target section row (`SELECT capacity FROM course_sections WHERE section_id = ? FOR UPDATE`) before counting active `ENROLLED` rows and inserting enrollment or promoting from waitlist.
3. Validate prerequisite cycles using `WITH RECURSIVE` inside a transaction before inserting into `course_prerequisites`.

*(Always acquire locks in a consistent order — e.g., student before section, or ascending IDs when locking multiple rows — to prevent deadlocks.)*

## 8. Planned Indexes (Validated via `EXPLAIN ANALYZE` in Phase 7)

PostgreSQL automatically indexes `PRIMARY KEY` and `UNIQUE` constraints, **not** foreign keys.

- `students(department_id)`
- `instructors(department_id)`
- `courses(department_id)`
- `course_sections(semester_id)`
- `course_sections(instructor_id)`
- `section_meetings(section_id)`
- `enrollments(section_id, status)`
- `enrollments(student_id, status)`
- `waitlist(section_id, status, joined_at, waitlist_id)`

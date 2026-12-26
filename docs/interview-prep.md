# CourseHub — Oracle Interview Preparation Guide

Prepared for the **Oracle Summer 2027 Project Intern** process (Database & Applications Development). Every answer is grounded directly in what we designed, built, and tested in this repository.

---

## 1. Schema Design & Normalization

### Q1: Why did you remove `student_course_history` and keep everything in `enrollments`?
- **Answer:** Storing completed courses in both `enrollments` and a separate `student_course_history` table duplicates the same academic fact and creates inconsistency risk (two sources of truth). Making `enrollments` durable — using `status` (`ENROLLED`, `COMPLETED`, `DROPPED`, `WITHDRAWN`), `final_grade`, and `dropped_at` — preserves full history in one place.
- **Follow-up:** *When would you reintroduce a separate table?* If we needed external/transferred credits that never had a university `course_sections` offering, or a dedicated audit log (`enrollment_events`) tracking every state transition.

### Q2: How does your schema satisfy 1NF, 2NF, and 3NF?
- **1NF:** Atomic columns and no repeating groups — e.g., `section_meetings` stores one row per meeting slot instead of `monday_time`, `tuesday_time`, etc.
- **2NF:** Every non-prime attribute depends on the entire candidate key (no partial dependencies on composite keys like `(course_id, prerequisite_course_id)` → `minimum_grade`).
- **3NF:** No transitive dependencies of non-key attributes on candidate keys — e.g., `department_name` lives in `departments`, not `students` (`student_id → department_id → department_name`), eliminating update, insertion, and deletion anomalies.

### Q3: Why is `course_sections` separate from `courses`?
- **Answer:** `courses` represents the catalog definition (`CS301`, 4 credits, description). `course_sections` represents a specific semester offering (`CS301`, `2026-2027 ODD`, Section `A`, instructor, capacity). Without splitting them, catalog metadata would repeat across every semester and section.

### Q4: Why use `grade_scale` instead of comparing grade letters alphabetically?
- **Answer:** String comparison breaks with scales like `A+` vs `A` or `O`/`A`/`B`. Linking `course_prerequisites.minimum_grade` and `enrollments.final_grade` to `grade_scale(grade)` lets SQL compare numeric `grade_points` cleanly (`MAX(gs.grade_points) >= min_gs.grade_points`).

---

## 2. Constraints, Integrity & Referential Actions

### Q5: Why can't a `CHECK` constraint prevent over-enrollment?
- **Answer:** A `CHECK` constraint only validates values inside a single row at write time; it cannot safely aggregate across rows in another table (`COUNT(*)` in `enrollments` vs `capacity` in `course_sections`). Even a naive trigger without row locking suffers race conditions under concurrent inserts.

### Q6: Why `ON DELETE RESTRICT` almost everywhere, but `ON DELETE CASCADE` on `section_meetings`?
- **Answer:** Deleting a department, student, course, or semester must never silently erase academic history — we deactivate rows via `status` (`INACTIVE`, `GRADUATED`, `CANCELLED`). `section_meetings` are purely dependent schedule rows owned by a section, so deleting an unused section cleanly cascades them.
- **Follow-up:** *`RESTRICT` vs `NO ACTION` in PostgreSQL?* `RESTRICT` is enforced immediately and cannot be deferred; `NO ACTION` can be deferred to transaction commit with `DEFERRABLE`.

### Q7: Why `GENERATED ALWAYS AS IDENTITY` instead of `SERIAL`?
- **Answer:** It follows the SQL standard and prevents accidental explicit ID inserts that could desynchronize sequences (unless `OVERRIDING SYSTEM VALUE` is deliberately used).

---

## 3. Transactions, Locking & Concurrency Control

### Q8: Walk through how you prevent two students from taking the last seat simultaneously.
- **Answer:** Inside a single ACID transaction (`conn.setAutoCommit(false)`):
  1. Lock the student row (`SELECT status FROM students WHERE student_id = ? FOR UPDATE`).
  2. Lock only the target section row (`SELECT ... FROM course_sections cs ... WHERE cs.section_id = ? FOR UPDATE OF cs`).
  3. Re-validate eligibility, credit limit, duplicate course, timetable overlap, and `COUNT(*) < capacity`.
  4. Insert `enrollments` and `COMMIT` (or `ROLLBACK` on any exception).
- **Verified:** `RegistrationConcurrencyIT.concurrentLastSeatEnrollment_allowsExactlyOneWinner` launches 10 concurrent threads against a 1-seat section — exactly 1 succeeds and 9 fail with `Section is full`.

### Q9: Why `FOR UPDATE OF cs` instead of plain `FOR UPDATE`?
- **Answer:** `lockSectionContext()` joins `course_sections`, `courses`, and `semesters`. Plain `FOR UPDATE` would also lock the shared `courses` and `semesters` rows, unnecessarily blocking unrelated sections in the same course or semester.

### Q10: How did you prevent deadlocks between `enrollStudent()` and `dropAndPromote()`?
- **Answer:**
  - `enrollStudent()` locks `students → course_sections`.
  - `dropAndPromote()` locks `course_sections` first, marks the drop, then iterates FIFO waitlist candidates using `SELECT status FROM students WHERE student_id = ? FOR UPDATE SKIP LOCKED`.
  - If a candidate is concurrently registering in another transaction, `SKIP LOCKED` skips them cleanly (leaving them `WAITING`) instead of blocking in a circular wait (`AB` vs `BA`).
  - If a candidate is locked successfully but fails eligibility (e.g., became `INACTIVE`, credit limit, timetable clash), they are marked `SKIPPED` and the loop continues to the next FIFO student.

### Q11: Why is `READ COMMITTED` safe here when we use `SELECT ... FOR UPDATE`?
- **Answer:** Under PostgreSQL's default `READ COMMITTED`, each statement sees a fresh snapshot *committed before that statement starts*. Once Transaction 2 blocks on Transaction 1's `FOR UPDATE` lock, after Transaction 1 commits, Transaction 2 re-reads the latest committed `enrollments` rows when executing `SELECT COUNT(*)`. Thus it sees the new count accurately without needing `SERIALIZABLE` retries.
- **Alternative:** `SERIALIZABLE` (SSI in PostgreSQL) eliminates the need for manual row locks at the cost of handling `SQLSTATE 40001` serialization failures with application retry loops.

### Q12: How do you prevent circular prerequisite chains (e.g., `A → B → C → A`)?
- **Answer:** `CHECK (course_id <> prerequisite_course_id)` catches self-cycles, but indirect cycles require graph traversal. `RegistrationDao.wouldCreatePrerequisiteCycle()` uses a `WITH RECURSIVE` CTE starting from `prerequisiteCourseId` (tracking visited nodes via an `ARRAY` path to avoid infinite loops) and rejects the insert if `courseId` is already reachable.

---

## 4. Indexing & Query Optimization

### Q13: What does PostgreSQL auto-index, and what did you add manually?
- **Answer:** PostgreSQL auto-indexes `PRIMARY KEY` and `UNIQUE` constraints — **not** foreign keys. We added explicit B-tree indexes on FK columns (`department_id`, `semester_id`, `instructor_id`, `section_id`) plus composite indexes aligned with query equality + ordering patterns:
  - `enrollments(section_id, status)`
  - `enrollments(student_id, status)`
  - `waitlist(section_id, status, joined_at, waitlist_id)` (supports FIFO `ORDER BY` without a separate sort!)
- **Follow-up:** *Why can't you blindly assume an index always speeds up queries?* On small tables (like our initial ~10-row seed), a `Seq Scan` is cheaper than random index I/O, so the planner ignores indexes. And every index adds write overhead on `INSERT`/`UPDATE`/`DELETE`.

### Q14: What is a subtle SQL bug you caught in Phase 3?
- **Answer:** Joining both `enrollments` and `waitlist` onto `course_sections` in the same query causes a Cartesian fan-out (`enrolled × waitlisted` rows per section). We caught this and fixed it with `COUNT(DISTINCT ...) FILTER (WHERE ...)`. We also sorted weekdays chronologically using `array_position(ARRAY['MON','TUE','WED','THU','FRI','SAT','SUN'], sm.day_of_week)` instead of alphabetical `ORDER BY`.

---

## 5. Java / JDBC Architecture

### Q15: Why do your DAO methods accept a `Connection` instead of opening one internally?
- **Answer:** Because the **service layer owns the transaction boundary**. Multiple DAO operations (lock student, lock section, check prereqs, check credits, insert enrollment) must share the *same* `Connection` and transaction so they commit or roll back atomically.

### Q16: Why pure JDBC instead of Hibernate / Spring Data JPA?
- **Answer:** For a database-centric project targeting Oracle's Database & Applications Development unit, pure JDBC keeps every SQL query, `PreparedStatement`, lock clause (`FOR UPDATE OF`, `SKIP LOCKED`), and transaction boundary explicit and transparent — plus prevents SQL injection via parameterized queries.

---

## 6. Known Limitations & Future Improvements
- **Connection pooling:** Currently uses `DriverManager.getConnection()` per operation; production apps should add **HikariCP**.
- **No REST/React layer yet:** Current interface is a CLI (`Main.java`) + JUnit integration tests; a thin HTTP/REST layer + React UI can sit cleanly above `RegistrationService`.
- **Single-section drop-before-re-enroll:** `UNIQUE (student_id, section_id)` allows one durable record per student-section pair (prevents re-enrolling in the *exact same* dropped section). Changing to a partial unique index `UNIQUE (student_id, section_id) WHERE status = 'ENROLLED'` would support re-enrolling in the same section while retaining history.
- **No `rooms` table:** Room conflicts/capacities aren't validated yet — adding a `rooms` table and a GiST exclusion constraint for overlapping room/time bookings is a great next extension.
- **Partial indexes:** On `enrollments` with millions of historical `COMPLETED` rows, `CREATE INDEX ... ON enrollments(section_id) WHERE status = 'ENROLLED'` would be much smaller and faster than indexing all statuses.
- **Concurrent prerequisite cycle check:** Adding an advisory lock or serializing edits to `course_prerequisites` prevents two concurrent admins from inserting `A → B` and `B → A` simultaneously.

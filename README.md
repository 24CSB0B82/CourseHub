# CourseHub — University Course Registration & Seat Allocation System

A medium-level, database-centric project built with **PostgreSQL**, **SQL**, **Java 17+**, **JDBC**, and **Maven** (optional React frontend). Designed to demonstrate relational database design, 3NF normalization, ACID transactions, row-level locking, concurrency control, indexing, and query optimization.

## Project Status

- [x] **Phase 1:** Requirements engineering, ER design, functional dependencies, 3NF normalization, constraint & concurrency plan ([docs/phase1-design.md](docs/phase1-design.md))
- [x] **Phase 2:** PostgreSQL Schema Implementation *(all 11 tables complete)*
  - [x] **Group 1:** `departments`, `students`, `instructors`, `courses` *(DDL, seed, 4/4 constraint tests passed)*
  - [x] **Group 2:** `semesters`, `course_sections`, `section_meetings` *(DDL, seed, 9/9 constraint tests passed)*
  - [x] **Group 3:** `grade_scale`, `course_prerequisites`, `enrollments`, `waitlist` *(DDL, seed, 10/10 constraint tests passed)*
- [x] **Phase 3:** Analytical & Operational SQL Queries *(11 verified queries in `sql/queries/`)*
- [x] **Phase 4:** Java 17 + Maven Wrapper + JDBC Architecture (`pom.xml`, `DatabaseConfig`, DAO/Service/Models)
- [x] **Phase 5:** Core Business Logic (Eligibility, Prerequisites, Credit Limits, Timetable Conflicts, Enroll, Drop)
- [x] **Phase 6:** Advanced DBMS (ACID Transactions, `SELECT ... FOR UPDATE`, `SKIP LOCKED` Waitlist Promotion, `WITH RECURSIVE` Cycle Check, 5/5 JUnit Concurrency Tests Passed)
- [x] **Phase 7:** Bulk-Data Benchmarking, Indexing (`04_indexes.sql`) & `EXPLAIN ANALYZE` Optimization ([docs/phase7-benchmarks.md](docs/phase7-benchmarks.md))
- [x] **Phase 8:** Architecture & Final Documentation

## Architecture

```mermaid
flowchart LR
    UI["React + Vite Frontend\n(localhost:5173)"] --> API["ApiServer.java\n(JDK HttpServer :8080)"]
    CLI["Main.java / JUnit Tests"] --> SVC["RegistrationService\n(ACID transactions & lock ordering)"]
    API --> SVC
    SVC --> DAO["RegistrationDao\n(Parameterized PreparedStatements)"]
    DAO --> DB[("PostgreSQL 16 (Docker)\n11 3NF Tables + 9 B-Tree Indexes")]
```

## Key Benchmark Highlights (50,000 Enrollments, 5,000 Waitlist Rows)
- **Active count per section:** `3.793 ms` (`Seq Scan`) → **`0.705 ms`** (`Bitmap Index Scan`, **5.4× faster**)
- **Active enrollments per student:** `0.213 ms` (filtered) → **`0.102 ms`** (exact index match, **2.1× faster**)
- **Top-10 FIFO waitlist:** `0.653 ms` (`Seq Scan` + `Sort`) → **`0.050 ms`** (`Index Scan`, no sort, **13.1× faster**)

Full measured query plans: [docs/phase7-benchmarks.md](docs/phase7-benchmarks.md)

## Repository Structure

```text
CourseHub/
├── docker-compose.yml          # Local PostgreSQL 16 setup
├── .env.example                # Environment template (copy to .env, never commit)
├── .gitignore
├── docs/
│   ├── phase1-design.md        # Approved requirements, ER diagram, FDs, 3NF design
│   └── phase7-benchmarks.md    # Real EXPLAIN ANALYZE before/after results
└── sql/
    ├── schema/
    │   ├── 01_master_tables.sql
    │   ├── 02_offerings_and_schedule.sql
    │   ├── 03_rules_and_registration.sql
    │   └── 04_indexes.sql
    ├── seed/
    │   ├── 01_master_seed.sql
    │   ├── 02_offerings_seed.sql
    │   └── 03_rules_seed.sql
    ├── tests/
    │   ├── 01_master_constraint_tests.sql
    │   ├── 02_offerings_constraint_tests.sql
    │   ├── 03_rules_constraint_tests.sql
    │   └── 04_explain_benchmark.sql
    └── queries/
        ├── 01_student_queries.sql
        └── 02_admin_analytics.sql
├── pom.xml
├── mvnw / mvnw.cmd             # Maven Wrapper (no global Maven install required)
├── src/
│   ├── main/java/com/coursehub/
│   │   ├── ApiServer.java          # Built-in JDK HttpServer REST API (:8080)
│   │   ├── Main.java               # CLI demo runner
│   │   ├── config/DatabaseConfig.java
│   │   ├── dao/RegistrationDao.java
│   │   ├── exception/
│   │   ├── model/
│   │   └── service/RegistrationService.java
│   └── test/java/com/coursehub/
│       └── RegistrationConcurrencyIT.java
└── frontend/                       # React + Vite web UI (:5173)
    ├── package.json
    ├── vite.config.js              # Proxies /api -> 127.0.0.1:8080
    └── src/
        ├── App.jsx
        ├── api.js
        └── index.css
```

## Quick Start (Docker PostgreSQL)

1. Copy `.env.example` to `.env` and set a local password:
   ```powershell
   Copy-Item .env.example .env
   ```
2. Start PostgreSQL:
   ```powershell
   docker compose up -d
   ```
3. Run schema, seed data, and constraint verification tests:
   ```powershell
   # Group 1
   docker exec -i coursehub-postgres psql -U coursehub_admin -d coursehub -v ON_ERROR_STOP=1 -f /sql/schema/01_master_tables.sql
   docker exec -i coursehub-postgres psql -U coursehub_admin -d coursehub -v ON_ERROR_STOP=1 -f /sql/seed/01_master_seed.sql
   docker exec -i coursehub-postgres psql -U coursehub_admin -d coursehub -v ON_ERROR_STOP=1 -f /sql/tests/01_master_constraint_tests.sql

   # Group 2
   docker exec -i coursehub-postgres psql -U coursehub_admin -d coursehub -v ON_ERROR_STOP=1 -f /sql/schema/02_offerings_and_schedule.sql
   docker exec -i coursehub-postgres psql -U coursehub_admin -d coursehub -v ON_ERROR_STOP=1 -f /sql/seed/02_offerings_seed.sql
   docker exec -i coursehub-postgres psql -U coursehub_admin -d coursehub -v ON_ERROR_STOP=1 -f /sql/tests/02_offerings_constraint_tests.sql
   # Group 3 (finishes all 11 tables)
   docker exec -i coursehub-postgres psql -U coursehub_admin -d coursehub -v ON_ERROR_STOP=1 -f /sql/schema/03_rules_and_registration.sql
   docker exec -i coursehub-postgres psql -U coursehub_admin -d coursehub -v ON_ERROR_STOP=1 -f /sql/seed/03_rules_seed.sql
   docker exec -i coursehub-postgres psql -U coursehub_admin -d coursehub -v ON_ERROR_STOP=1 -f /sql/tests/03_rules_constraint_tests.sql

   # Phase 7 B-tree indexes & self-contained rolled-back EXPLAIN ANALYZE benchmark
   docker exec -i coursehub-postgres psql -U coursehub_admin -d coursehub -v ON_ERROR_STOP=1 -f /sql/schema/04_indexes.sql
   docker exec -i coursehub-postgres psql -U coursehub_admin -d coursehub -v ON_ERROR_STOP=1 -f /sql/tests/04_explain_benchmark.sql
   ```
4. Run the Java 17 concurrency integration tests (ensure `JAVA_HOME` points to JDK 17):
   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
   .\mvnw.cmd test -Dtest=RegistrationConcurrencyIT
   ```
5. Start the full-stack app (two terminals):
   ```powershell
   # Terminal 1 — Java REST API (http://127.0.0.1:8080)
   $env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
   .\mvnw.cmd -q exec:java

   # Terminal 2 — React + Vite Frontend (http://127.0.0.1:5173)
   cd frontend
   npm install
   npm run dev
   ```
6. Open an interactive `psql` session inside the container:
   ```powershell
   docker exec -it coursehub-postgres psql -U coursehub_admin -d coursehub
   ```

> **Note on GitHub:** Never commit `.env` or live database data. This repository tracks SQL scripts, Java source code, configuration templates, and documentation so anyone can reproduce the database from scratch.

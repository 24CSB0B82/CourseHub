# CourseHub — University Course Registration & Seat Allocation System

A medium-level, database-centric project built with **PostgreSQL**, **SQL**, **Java 17+**, **JDBC**, and **Maven** (optional React frontend). Designed to demonstrate relational database design, 3NF normalization, ACID transactions, row-level locking, concurrency control, indexing, and query optimization.

## Project Status

- [x] **Phase 1:** Requirements engineering, ER design, functional dependencies, 3NF normalization, constraint & concurrency plan ([docs/phase1-design.md](docs/phase1-design.md))
- [x] **Phase 2:** PostgreSQL Schema Implementation *(all 11 tables complete)*
  - [x] **Group 1:** `departments`, `students`, `instructors`, `courses` *(DDL, seed, 4/4 constraint tests passed)*
  - [x] **Group 2:** `semesters`, `course_sections`, `section_meetings` *(DDL, seed, 9/9 constraint tests passed)*
  - [x] **Group 3:** `grade_scale`, `course_prerequisites`, `enrollments`, `waitlist` *(DDL, seed, 10/10 constraint tests passed)*
- [x] **Phase 3:** Analytical & Operational SQL Queries *(11 verified queries in `sql/queries/`)*
- [ ] **Phase 4:** Java 17 + Maven + JDBC Architecture
- [ ] **Phase 5:** Core Business Logic (Eligibility, Enroll, Drop)
- [ ] **Phase 6:** Advanced DBMS (ACID Transactions, `SELECT ... FOR UPDATE`, Concurrency, FIFO Waitlist Promotion)
- [ ] **Phase 7:** Testing, Indexing & `EXPLAIN ANALYZE` Optimization
- [ ] **Phase 8:** Documentation & Interview Preparation

## Repository Structure

```text
CourseHub/
├── docker-compose.yml          # Local PostgreSQL 16 setup
├── .env.example                # Environment template (copy to .env, never commit)
├── .gitignore
├── docs/
│   └── phase1-design.md        # Approved requirements, ER diagram, FDs, 3NF design
└── sql/
    ├── schema/
    │   ├── 01_master_tables.sql
    │   ├── 02_offerings_and_schedule.sql
    │   └── 03_rules_and_registration.sql
    ├── seed/
    │   ├── 01_master_seed.sql
    │   ├── 02_offerings_seed.sql
    │   └── 03_rules_seed.sql
    ├── tests/
    │   ├── 01_master_constraint_tests.sql
    │   ├── 02_offerings_constraint_tests.sql
    │   └── 03_rules_constraint_tests.sql
    └── queries/
        ├── 01_student_queries.sql
        └── 02_admin_analytics.sql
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
   ```
4. Open an interactive `psql` session inside the container:
   ```powershell
   docker exec -it coursehub-postgres psql -U coursehub_admin -d coursehub
   ```

> **Note on GitHub:** Never commit `.env` or live database data. This repository tracks SQL scripts, Java source code, configuration templates, and documentation so anyone can reproduce the database from scratch.

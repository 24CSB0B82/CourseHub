# CourseHub — Phase 7: Indexing & `EXPLAIN ANALYZE` Benchmarks

All numbers below were measured against **PostgreSQL 16 (`postgres:16-alpine`)** using the self-contained, rolled-back benchmark script [04_explain_benchmark.sql](../sql/tests/04_explain_benchmark.sql).

## Dataset Inside Benchmark Transaction
- `5,000` synthetic students
- `20` benchmark sections (`2099-2100 ODD`)
- `50,000` enrollments (`2,500` per section; `60%` `ENROLLED`, `25%` `COMPLETED`, `15%` `DROPPED`)
- `5,000` waitlist rows (`250` per section; `80%` `WAITING`, `20%` `SKIPPED`)
- `ANALYZE` executed before and after creating the 9 indexes in [04_indexes.sql](../sql/schema/04_indexes.sql).

## Measured Results (Before vs After B-Tree Indexes)

| Query | Before Indexes | After Indexes | Speedup |
|---|---|---|---|
| **Q1** Active enrollment count for one section (`section_id = 17, status = 'ENROLLED'`) | `Seq Scan` (`48,513` rows removed), cost `1221.96`, **`3.793 ms`** | `Bitmap Index Scan` + `Bitmap Heap Scan` on `idx_enrollments_section_status`, cost `517.92`, **`0.705 ms`** | **5.4× faster** |
| **Q2** Active enrollments for one student (`student_id = 31, status = 'ENROLLED'`) | `Index Scan` on `uq_enrollments_student_section` (`8` rows filtered), cost `41.94`, **`0.213 ms`** | `Index Scan` on `idx_enrollments_student_status` (`0` rows filtered), cost `27.78`, **`0.102 ms`** | **2.1× faster** |
| **Q3** Top-10 FIFO waitlist (`ORDER BY joined_at, waitlist_id LIMIT 10`) | `Seq Scan` + `top-N heapsort` (`4,802` rows removed), cost `121.38`, **`0.653 ms`** | `Index Scan` on `idx_waitlist_section_status_fifo` (**no Sort node**), cost `9.27`, **`0.050 ms`** | **13.1× faster** |

## Key Optimizer Observations
1. **Why Q3 dropped from `0.653 ms` to `0.050 ms` (13.1×):** The composite index `(section_id, status, joined_at, waitlist_id)` matches both the equality filters (`section_id`, `status`) *and* the `ORDER BY joined_at, waitlist_id` key order, allowing PostgreSQL to stream the first 10 matching index entries and stop immediately without sorting.
2. **Why Q1 used `Bitmap Heap Scan` instead of `Index Only Scan`:** Because the synthetic rows were inserted inside the same open transaction (not yet `VACUUM`ed), PostgreSQL's visibility map did not mark those heap pages all-visible yet. In production after `VACUUM`/`autovacuum`, `COUNT(*)` over a covering index can use an `Index Only Scan` with zero heap fetches for visible pages.
3. **Why Q2 still improved even with an existing `UNIQUE` index:** `uq_enrollments_student_section` already indexed `(student_id, section_id)`, which avoided a sequential scan — adding `status` as the second column in `idx_enrollments_student_status` eliminated the post-scan `Filter` step (`Rows Removed by Filter: 8` → `0`).
4. **Why we didn't benchmark on the tiny ~10-row seed:** With only a handful of rows, PostgreSQL rightly prefers `Seq Scan` because random index lookups cost more than reading a single 8 KB heap page.
5. **Reproduce it yourself:**
   ```powershell
   docker exec -i coursehub-postgres psql -U coursehub_admin -d coursehub -v ON_ERROR_STOP=1 -f /sql/tests/04_explain_benchmark.sql
   ```
   The script ends with `ROLLBACK;`, so your seeded database stays clean.

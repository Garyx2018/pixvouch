# MySQL 8 Composite Indexing Benchmark (`EXPLAIN ANALYZE`)

This document explains the composite B-Tree indexes defined in [`V1__init_schema.sql`](../backend/src/main/resources/db/migration/V1__init_schema.sql), why their column ordering matters, and how to reproduce and record exact `EXPLAIN ANALYZE` results using [`infra/benchmark/explain_benchmark.sql`](../infra/benchmark/explain_benchmark.sql).

## Why These Composite Indexes Matter

### 1. `idx_reviews_weekly (project_id, status, created_at)` on `design_reviews`
Weekly report queries filter by equality on `project_id` and `status`, followed by a range predicate and ordering on `created_at`:

```sql
SELECT id, screen_name, version_number, match_score, created_at
FROM design_reviews
WHERE project_id = ?
  AND status = 'APPROVED'
  AND created_at >= DATE_SUB(NOW(), INTERVAL 7 DAY)
ORDER BY created_at DESC;
```

- **Leftmost-Prefix Rule (Equality Before Range)**: Placing equality columns (`project_id`, `status`) first and the range/sort column (`created_at`) last allows InnoDB to jump straight to the exact `(project_id, status)` B-Tree slice and perform a tight **Backward Index Range Scan** without a `filesort` or scanning unrelated projects/months.
- If `created_at` were placed first, MySQL would have to scan all projects' rows inside the 7-day window and filter `project_id` and `status` afterwards.

### 2. `idx_pins_review_status (review_id, status)` on `feedback_pins`
Every time a `CLIENT` or `MANAGER` clicks **Approve Screen** (or lists review summaries with open pin counts), PixVouch checks whether any `OPEN` pins remain for a review:

```sql
SELECT COUNT(*)
FROM feedback_pins
WHERE review_id = ?
  AND status = 'OPEN';
```

- Because both filtered columns live inside `idx_pins_review_status (review_id, status)`, InnoDB answers `COUNT(*)` via a **Covering Index Lookup** (`Using index`) without touching the clustered table rows at all.

---

## How to Run the Benchmark

The repeatable benchmark script seeds **20,000** `design_reviews` across 5 projects and **50,000** `feedback_pins`, runs `ANALYZE TABLE`, and executes `EXPLAIN ANALYZE` with `IGNORE INDEX` vs. normal indexed execution.

### Option A: Against Local MySQL 8

```bash
mysql -u pixvouch -p pixvouch < infra/benchmark/explain_benchmark.sql | tee docs/benchmark-output.txt
```

### Option B: Against Docker Compose MySQL 8.4

```bash
source .env
docker compose --env-file .env -f infra/docker-compose.yml exec -T mysql \
  mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" \
  < infra/benchmark/explain_benchmark.sql | tee docs/benchmark-output.txt
```

### Cleanup Benchmark Seed Rows

Once you have captured your `EXPLAIN ANALYZE` results, remove the synthetic benchmark rows (real application data is untouched):

```sql
DELETE FROM projects WHERE name LIKE '__BENCHMARK_PROJECT_%';
DELETE FROM users WHERE email = 'bench-owner@pixvouch.local';
```

---

## Capturing & Recording Results

Paste your captured `EXPLAIN ANALYZE` output from `docs/benchmark-output.txt` into the summary table and raw blocks below so you can reference concrete timings in interviews.

### Summary Comparison Template (20,000 Reviews / 50,000 Pins)

| Query | Plan Strategy | Actual Time (ms) | Rows Examined | Notes |
| --- | --- | --- | --- | --- |
| **1A. Weekly Reviews (`IGNORE INDEX`)** | Table scan + Filter + Sort | `_record here_` | ~20,000 | Full InnoDB table scan + filesort |
| **1B. Weekly Reviews (`idx_reviews_weekly`)** | Backward index range scan | `_record here_` | ~30–40 | Direct `(project_id, status, created_at)` range scan |
| **2A. Open Pins Count (`IGNORE INDEX`)** | Table scan + Filter | `_record here_` | ~50,000 | Scans all pins across all reviews |
| **2B. Open Pins Count (`idx_pins_review_status`)** | Covering index lookup | `_record here_` | ~200 | Index-only count (`Using index`), zero table lookups |

### Raw `EXPLAIN ANALYZE` Output (Replace After Local Run)

```text
-- Paste output from Query 1A (IGNORE INDEX) vs Query 1B (idx_reviews_weekly) here
```

```text
-- Paste output from Query 2A (IGNORE INDEX) vs Query 2B (idx_pins_review_status) here
```

### Inspecting MySQL Slow Query Log (Docker Stack)

`infra/docker-compose.yml` enables MySQL's slow query log (`--long-query-time=0.2 --log-queries-not-using-indexes=1`). Inspect captured unindexed or slow queries with:

```bash
docker compose --env-file .env -f infra/docker-compose.yml exec mysql \
  tail -n 50 /var/lib/mysql/slow.log
```

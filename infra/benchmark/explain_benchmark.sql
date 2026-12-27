-- PixVouch MySQL 8 / 8.4 Indexing Benchmark (Repeatable & Idempotent)
-- Compares EXPLAIN ANALYZE with IGNORE INDEX vs. composite B-Tree indexes:
--   1. idx_reviews_weekly (project_id, status, created_at)
--   2. idx_pins_review_status (review_id, status)
--
-- Usage (local MySQL):
--   mysql -u pixvouch -p pixvouch < infra/benchmark/explain_benchmark.sql
--
-- Usage (Docker Compose):
--   docker compose --env-file .env -f infra/docker-compose.yml exec -T mysql \
--     mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < infra/benchmark/explain_benchmark.sql

SET SESSION cte_max_recursion_depth = 60000;

-- 1. Clean up any previous benchmark data (cascades to design_reviews & feedback_pins)
DELETE FROM projects WHERE name LIKE '__BENCHMARK_PROJECT_%';
DELETE FROM users WHERE email = 'bench-owner@pixvouch.local';

-- 2. Seed benchmark owner and 5 projects (for realistic project_id selectivity)
INSERT INTO users (full_name, email, password_hash, role)
VALUES ('Benchmark Owner', 'bench-owner@pixvouch.local', '$2a$10$benchmarkplaceholderhash000000000000000000000000000000', 'DEVELOPER');

SET @bench_user_id = LAST_INSERT_ID();

INSERT INTO projects (name, client_name, owner_id, status) VALUES
    ('__BENCHMARK_PROJECT_1__', 'Acme Corp', @bench_user_id, 'ACTIVE'),
    ('__BENCHMARK_PROJECT_2__', 'Globex Corp', @bench_user_id, 'ACTIVE'),
    ('__BENCHMARK_PROJECT_3__', 'Initech', @bench_user_id, 'ACTIVE'),
    ('__BENCHMARK_PROJECT_4__', 'Umbrella Labs', @bench_user_id, 'ACTIVE'),
    ('__BENCHMARK_PROJECT_5__', 'Stark Design', @bench_user_id, 'ACTIVE');

SELECT id INTO @p1 FROM projects WHERE name = '__BENCHMARK_PROJECT_1__' LIMIT 1;
SELECT id INTO @p2 FROM projects WHERE name = '__BENCHMARK_PROJECT_2__' LIMIT 1;
SELECT id INTO @p3 FROM projects WHERE name = '__BENCHMARK_PROJECT_3__' LIMIT 1;
SELECT id INTO @p4 FROM projects WHERE name = '__BENCHMARK_PROJECT_4__' LIMIT 1;
SELECT id INTO @p5 FROM projects WHERE name = '__BENCHMARK_PROJECT_5__' LIMIT 1;

-- 3. Seed 20,000 design_reviews distributed across 5 projects, 3 statuses, and 180 days
INSERT INTO design_reviews (
    project_id,
    screen_name,
    version_number,
    design_img_path,
    build_img_path,
    diff_img_path,
    match_score,
    status,
    created_at
)
WITH RECURSIVE seq(n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 20000
)
SELECT
    CASE (n % 5)
        WHEN 0 THEN @p1
        WHEN 1 THEN @p2
        WHEN 2 THEN @p3
        WHEN 3 THEN @p4
        ELSE @p5
    END AS project_id,
    CONCAT('Screen-', (n % 40) + 1) AS screen_name,
    FLOOR((n - 1) / 200) + 1 AS version_number,
    CONCAT('bench-design-', n, '.png') AS design_img_path,
    CONCAT('bench-build-', n, '.png') AS build_img_path,
    CONCAT('bench-diff-', n, '.png') AS diff_img_path,
    ROUND(80.00 + ((n % 2000) / 100.0), 2) AS match_score,
    CASE (n % 10)
        WHEN 0 THEN 'APPROVED'
        WHEN 1 THEN 'APPROVED'
        WHEN 2 THEN 'NEEDS_CHANGES'
        WHEN 3 THEN 'NEEDS_CHANGES'
        WHEN 4 THEN 'NEEDS_CHANGES'
        ELSE 'PENDING'
    END AS status,
    TIMESTAMPADD(DAY, -(n % 180), NOW()) AS created_at
FROM seq;

-- Pick a target review belonging to Project 1 and seed 50,000 feedback_pins
SELECT MIN(id), MAX(id) INTO @p1_min_rev, @p1_max_rev
FROM design_reviews
WHERE project_id = @p1;

SET @target_review_id = @p1_min_rev;

-- Seed 2,000 pins directly on @target_review_id (10% OPEN, 90% RESOLVED)
INSERT INTO feedback_pins (
    review_id,
    author_id,
    pos_x,
    pos_y,
    comment_text,
    status,
    created_at,
    resolved_at
)
WITH RECURSIVE seq(n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 2000
)
SELECT
    @target_review_id,
    @bench_user_id,
    ROUND((n * 37 % 10000) / 100.0, 2),
    ROUND((n * 53 % 10000) / 100.0, 2),
    CONCAT('Benchmark feedback pin #', n),
    IF(n % 10 = 0, 'OPEN', 'RESOLVED'),
    TIMESTAMPADD(HOUR, -(n % 720), NOW()),
    IF(n % 10 = 0, NULL, NOW())
FROM seq;

-- Seed 48,000 additional pins spread across valid Project 1 reviews (total = 50,000 pins)
INSERT INTO feedback_pins (
    review_id,
    author_id,
    pos_x,
    pos_y,
    comment_text,
    status,
    created_at,
    resolved_at
)
WITH RECURSIVE seq(n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 48000
),
p1_reviews AS (
    SELECT id, ROW_NUMBER() OVER (ORDER BY id) AS rn
    FROM design_reviews
    WHERE project_id = @p1
),
p1_count AS (
    SELECT COUNT(*) AS cnt FROM p1_reviews
)
SELECT
    r.id,
    @bench_user_id,
    ROUND((seq.n * 19 % 10000) / 100.0, 2),
    ROUND((seq.n * 29 % 10000) / 100.0, 2),
    CONCAT('Distributed pin #', seq.n),
    IF(seq.n % 8 = 0, 'OPEN', 'RESOLVED'),
    TIMESTAMPADD(HOUR, -(seq.n % 2000), NOW()),
    IF(seq.n % 8 = 0, NULL, NOW())
FROM seq
CROSS JOIN p1_count c
JOIN p1_reviews r ON r.rn = ((seq.n - 1) % c.cnt) + 1;

-- Refresh InnoDB optimizer statistics before running EXPLAIN ANALYZE
ANALYZE TABLE design_reviews, feedback_pins;

SELECT
    (SELECT COUNT(*) FROM design_reviews WHERE project_id IN (@p1, @p2, @p3, @p4, @p5)) AS seeded_reviews,
    (SELECT COUNT(*) FROM feedback_pins WHERE author_id = @bench_user_id) AS seeded_pins;

-- ============================================================================
-- BENCHMARK 1: Weekly Approved Reviews Query (last 7 days for target project)
-- ============================================================================

SELECT '=== 1A: Weekly Query WITHOUT Composite Index (IGNORE INDEX) ===' AS benchmark_step;
EXPLAIN ANALYZE
SELECT id, screen_name, version_number, match_score, created_at
FROM design_reviews IGNORE INDEX (idx_reviews_weekly, idx_reviews_screen_ver)
WHERE project_id = @p1
  AND status = 'APPROVED'
  AND created_at >= DATE_SUB(NOW(), INTERVAL 7 DAY)
ORDER BY created_at DESC;

SELECT '=== 1B: Weekly Query WITH Composite Index idx_reviews_weekly (project_id, status, created_at) ===' AS benchmark_step;
EXPLAIN ANALYZE
SELECT id, screen_name, version_number, match_score, created_at
FROM design_reviews
WHERE project_id = @p1
  AND status = 'APPROVED'
  AND created_at >= DATE_SUB(NOW(), INTERVAL 7 DAY)
ORDER BY created_at DESC;

-- ============================================================================
-- BENCHMARK 2: Open Feedback Pins Count / Lookup Query (for approval gate)
-- ============================================================================

SELECT '=== 2A: Open Pins Query WITHOUT Composite Index (IGNORE INDEX) ===' AS benchmark_step;
EXPLAIN ANALYZE
SELECT COUNT(*)
FROM feedback_pins IGNORE INDEX (idx_pins_review_status)
WHERE review_id = @target_review_id
  AND status = 'OPEN';

SELECT '=== 2B: Open Pins Query WITH Composite Index idx_pins_review_status (review_id, status) ===' AS benchmark_step;
EXPLAIN ANALYZE
SELECT COUNT(*)
FROM feedback_pins
WHERE review_id = @target_review_id
  AND status = 'OPEN';

-- Optional cleanup after capturing results:
-- DELETE FROM projects WHERE name LIKE '__BENCHMARK_PROJECT_%';
-- DELETE FROM users WHERE email = 'bench-owner@pixvouch.local';

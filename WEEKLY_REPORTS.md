# PixVouch Weekly Engineering Reports

## Week 1 — Milestone 1: Repository Setup, Schema & Core Auth/Project API

### Completed
- Initialized clean multi-folder repository structure (`backend/`, `frontend/`, `infra/`, `docs/`).
- Locked in MySQL 8 Flyway schema (`V1__init_schema.sql`) covering `users`, `projects`, `design_reviews`, `feedback_pins`, `approvals`, and `weekly_reports` with composite indexes, percentage coordinates (`DECIMAL(5,2)`), `client_id` scoping, `version_number` tracking, and `VARCHAR` + `CHECK` constraints for Hibernate `ddl-auto=validate` compatibility.
- Built Milestone 1 Spring Boot 3.4 / Java 21 REST API:
  - Stateless Spring Security 6 + JJWT filter chain and BCrypt password hashing.
  - Immutable Java `record` DTOs with Bean Validation (`@Valid`) and zero Lombok boilerplate.
  - Role- and ownership-scoped `ProjectService` (`DEVELOPER`, `MANAGER`, `CLIENT`).
  - Global `@RestControllerAdvice` consistent JSON error payloads and Swagger UI Bearer JWT configuration.
- Verified with 33 JUnit 5 + Mockito + MockMvc tests (`mvn test`).

---

## Week 2 — Milestone 2: Pixel-Diff Engine, File Storage, Pins & Approvals

### Completed
- Mapped `DesignReview`, `FeedbackPin`, and `Approval` entities cleanly to the immutable V1 Flyway schema using `@JdbcTypeCode(SqlTypes.VARCHAR)` for enums and `@JdbcTypeCode(SqlTypes.LONGVARCHAR)` + `columnDefinition = "TEXT"` for `TEXT` columns.
- Built `FileStorageService` with `ImageIO` content-based PNG/JPEG validation, 10 MB upload caps, UUID filenames, path-traversal guards, and orphan-file cleanup on failure.
- Implemented deterministic `PixelDiffService` (`BufferedImage.TYPE_INT_ARGB`, configurable RGB channel threshold, exact `BigDecimal` match score, `#FF0066` mismatch heatmap PNG, explicit 400 dimension-mismatch diagnostics).
- Added versioned review upload (`v1 -> v2`), authenticated image streaming (`Cache-Control: private, max-age=3600`), percentage coordinate pinning (`PENDING -> NEEDS_CHANGES`, `409` on `APPROVED`), pin resolution, and immutable `Approval` lock (`409` if `OPEN` pins remain).
- Expanded test suite to 74 passing tests (`mvn test`).

---

## Week 3 — Milestone 3: Weekly PDF Reports, Caching, CORS & Responsive Frontend

### Completed
- Added `WeeklyReport` entity, OpenPDF 2.4.1 A4 executive report generator (`WeeklyReportPdfGenerator`), and `/api/v1/projects/{id}/reports/weekly` + `/api/v1/reports/{id}/pdf` endpoints aggregating review counts, `v1 -> v2` score deltas, open/resolved pins, and approvals.
- Enabled Spring Caching (`ConcurrentMapCacheManager`) via `ProjectCacheService` with post-RBAC caching and targeted per-project cache eviction on review, pin, approval, and report mutations.
- Added `GET /api/v1/users/clients` directory helper and env-configurable CORS in `SecurityConfig`.
- Built zero-build modular HTML5/CSS3/ES6+ SPA in `frontend/` (`#/login`, `#/projects`, `#/projects/:id`, `#/reviews/:id`) featuring authenticated Blob image/PDF loading with Object URL revocation, 3 visual QA modes (Side-by-Side, Diff Overlay, Before/After Swipe), interactive percentage pinning with bidirectional sidebar sync, and weekly report preview/download.
- Generated 3 crisp `1280x720` demo assets (`landing-design.png`, `landing-build-v1.png` at `88.93%`, `landing-build-v2.png` at `99.86%`).
- Expanded backend test suite to 86 passing tests (`mvn test`).

---

## Week 4 — Milestone 4: Nginx, Apache, Docker Compose & MySQL Benchmark

### Completed
- Added same-origin API auto-detection in `frontend/js/config.js` (`http://localhost:8080` on dev ports `5500`/`3000`; same-origin `""` behind Nginx on port `80`/`443`).
- Created production `infra/nginx.conf` (`gzip on`, 7-day static asset `Cache-Control`, `client_max_body_size 25M`, `^~` prefix reverse-proxy rules for `/api/`, `/swagger-ui`, and `/v3/api-docs` with `X-Real-IP`, `X-Forwarded-For`, and `X-Forwarded-Proto`).
- Created `infra/apache-vhost.conf` (port `8081` with `mod_rewrite` clean URLs, `mod_headers`, and `mod_deflate`) serving the companion PixVouch System Status & Architecture portal (`infra/status-site/index.html`).
- Containerized the full stack via multi-stage non-root `backend/Dockerfile`, `infra/docker-compose.yml` (MySQL 8.4 with slow query log + persistent volumes, Spring Boot backend, Nginx `:80`, Apache `:8081`), and `.env.example` with zero hardcoded secrets.
- Created repeatable 20k-review / 50k-pin `EXPLAIN ANALYZE` SQL benchmark (`infra/benchmark/explain_benchmark.sql`) and documentation (`docs/MYSQL_BENCHMARK.md`).
- Updated `README.md` with Mermaid architecture diagram, deterministic-vs-LLM rationale, deployment guides, and interview architecture highlights.
- Verified `mvn test` (86/86 passing), `docker compose config`, `nginx.conf` / `apache-vhost.conf` syntax, and JS syntax checks.

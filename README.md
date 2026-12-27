# PixVouch — Design-to-Build Visual QA & Client Sign-Off Platform

PixVouch is a full-stack visual quality assurance platform that compares Figma design exports against live implemented screenshots using a **deterministic Java pixel-diff engine**, anchors percentage-based feedback pins across screen sizes, enforces formal client/manager sign-off gates, and exports executive weekly PDF work reports.

Built across four disciplined milestones with **Java 21**, **Spring Boot 3.4**, **Spring Security 6 (JWT)**, **Spring Data JPA**, **Flyway**, **MySQL 8.4**, **OpenPDF**, **Spring Caching**, **Nginx**, **Apache HTTP Server**, **Docker Compose**, and a zero-build **HTML5 / CSS3 / Vanilla ES6+** frontend.

---

## System Architecture

```mermaid
flowchart LR
    Browser["Browser (Responsive ES6+ SPA)"]
    Nginx["Nginx :80 (Static SPA, Gzip, 25MB Upload Limit, Reverse Proxy)"]
    Apache["Apache 2.4 :8081 (mod_rewrite Status & Architecture Portal)"]
    API["Spring Boot 3.4 :8080 (JWT Security, PixelDiff Engine, OpenPDF, Spring Cache)"]
    MySQL[("MySQL 8.4 :3306 (Flyway V1 Schema, Composite Indexes, Slow Query Log)")]
    Disk[("Persistent Disk Volume (/app/uploads & /app/uploads/reports)")]

    Browser -->|"GET / (HTML, CSS, JS)"| Nginx
    Browser -->|"/api/v1/* & /swagger-ui*"| Nginx
    Browser -->|"GET /status, /architecture"| Apache
    Nginx -->|"proxy_pass + X-Forwarded-*"| API
    API -->|"JPA + EntityGraph + Flyway"| MySQL
    API -->|"PNG/JPEG + Heatmaps + PDFs"| Disk
```

---

## Core Features

- **Role-Based Access Control (Stateless JWT)**:
  - `DEVELOPER`: Create/update owned projects, upload design/build pairs, resolve pins, generate weekly PDF reports.
  - `MANAGER`: Organization-wide project visibility, review uploads, pinning, pin resolution, formal approvals, and reporting.
  - `CLIENT`: Scoped strictly to assigned projects (`projects.client_id`), inspect pixel-diff heatmaps, drop feedback pins, and formally approve screens.
- **Deterministic Pixel-Diff Engine**:
  - Loads PNG/JPEG uploads into `BufferedImage (TYPE_INT_ARGB)`, rejects dimension mismatches with explicit `400 Bad Request` diagnostics, compares per-channel RGB deltas against a configurable threshold (default `10`), computes exact 2-decimal `match_score`, and generates a dimmed grayscale + `#FF0066` mismatch heatmap PNG.
  - Auto-increments `version_number` (`v1 -> v2 -> ...`) per `(project_id, screen_name)`.
- **Interactive Visual QA Workspace**:
  - Three comparison modes: **Side-by-Side** (Design | Build | Diff Heatmap), **Diff Overlay** (toggle + opacity slider), and **Before/After Swipe Slider**.
  - Percentage coordinate pinning (`DECIMAL(5,2)`, `0.00–100.00`) locked accurately across desktop, tablet, and mobile viewports with bidirectional pin ↔ sidebar card highlighting.
  - Immutable approval gate: blocks approval (`409 Conflict`) while `OPEN` pins remain and locks `APPROVED` reviews against new pins.
- **Weekly Executive Work Reports & PDF Export**:
  - Aggregates weekly review counts, version score deltas (`v1 -> v2`), open vs. resolved pins, and formal approvals into a downloadable A4 PDF (`OpenPDF`) and structured web preview.
- **Dual Web Server Production Setup**:
  - **Nginx (:80)** serves the SPA with `gzip`, asset `Cache-Control`, and `client_max_body_size 25M`, proxying `/api/*`, `/swagger-ui*`, and `/v3/api-docs*`.
  - **Apache (:8081)** serves the companion System Status & Architecture portal (`infra/status-site/`) using `mod_rewrite` clean URLs.

---

## Tech Stack

| Layer | Technology | Role in PixVouch |
| --- | --- | --- |
| **Backend** | Java 21, Spring Boot 3.4.13, Maven | Pure Java 21 `record` DTOs (no Lombok), REST controllers, Bean Validation |
| **Security** | Spring Security 6, JJWT 0.12.6, BCrypt | Stateless Bearer JWT filter, `@PreAuthorize`, env-configurable CORS |
| **Persistence** | Spring Data JPA, Flyway, MySQL 8.4 | `ddl-auto=validate`, `open-in-view: false`, `@EntityGraph`, composite indexes |
| **QA & Reporting** | `javax.imageio.ImageIO`, `BufferedImage`, OpenPDF 2.4.1 | Deterministic pixel-diff heatmap engine & A4 weekly PDF generator |
| **Caching** | Spring Cache (`ConcurrentMapCacheManager`) | Post-RBAC caching for read-heavy project review/report lists with targeted eviction |
| **Frontend** | HTML5, CSS3, Vanilla ES6+ Modules | Hash router, native `<dialog>`, authenticated Blob media/PDF streaming |
| **Infrastructure** | Nginx 1.27, Apache 2.4, Docker Compose | Reverse proxy, dual-server routing, non-root Alpine container, persistent volumes |
| **Testing** | JUnit 5, Mockito, Spring MockMvc | 86 automated unit & web-layer tests (no live MySQL required) |

---

## Why Deterministic Java Beats LLMs for Visual QA

1. **Zero Hallucinations & Exact Reproducibility**: Vision-language models frequently miss 4–12px layout shifts or hallucinate CSS bugs that don't exist. Comparing RGBA pixel buffers with a deterministic per-channel threshold produces the exact same `match_score` and heatmap every run.
2. **Exact Spatial Pinpointing**: Every mismatched pixel is highlighted directly in `#FF0066` at exact `(x, y)` coordinates, letting engineers fix spacing, color tokens, and alignment issues immediately.
3. **Sub-100ms Latency & Zero Token Cost**: Processing a `1280x720` PNG pair in Java takes tens of milliseconds on a single CPU core with zero external API keys, rate limits, or recurring per-screenshot inference fees.
4. **Objective Version Tracking**: Storing exact `DECIMAL(5,2)` scores per version (`v1: 88.93% -> v2: 99.86%`, `+10.93%`) gives managers and clients auditable proof of visual regression fixes in weekly PDF reports.

---

## Quickstart

### 1. Local Development (IntelliJ IDEA / CLI + Python Static Server)

```bash
# Run all 86 backend unit & web-layer tests (no live MySQL needed)
cd backend && mvn test

# Start Spring Boot against a local MySQL 8 database named `pixvouch`
DB_USERNAME=pixvouch DB_PASSWORD=pixvouch mvn spring-boot:run

# In a second terminal, serve the zero-build frontend on port 5500
cd frontend && python3 -m http.server 5500
```

- **Frontend (Local Dev)**: `http://localhost:5500` (auto-detects API at `http://localhost:8080`)
- **Swagger UI**: `http://localhost:8080/swagger-ui.html`
- **Ready-to-Test Demo Assets**: Upload `docs/sample-assets/landing-design.png` alongside `landing-build-v1.png` (`88.93%`) and then `landing-build-v2.png` (`99.86%`).

### 2. Full Containerized Stack (Docker Compose)

```bash
cp .env.example .env
# Edit .env with strong MYSQL_PASSWORD, MYSQL_ROOT_PASSWORD, and a 32+ char JWT_SECRET

docker compose --env-file .env -f infra/docker-compose.yml up --build -d
```

- **Main App (Nginx :80)**: `http://localhost/` (frontend auto-switches to same-origin `/api/v1/...`)
- **Swagger UI (via Nginx :80)**: `http://localhost/swagger-ui.html`
- **Status & Architecture Portal (Apache :8081)**: `http://localhost:8081/status`

### 3. Ubuntu / Azure VM Deployment (Nginx + Apache + Systemd)

```bash
# 1. Build backend JAR & prepare disk storage
cd backend && mvn -B -DskipTests package
sudo mkdir -p /opt/pixvouch/uploads /var/www/pixvouch /var/www/pixvouch-status
sudo cp target/*.jar /opt/pixvouch/pixvouch-backend.jar
sudo cp -r ../frontend /var/www/pixvouch/frontend
sudo cp -r ../infra/status-site/* /var/www/pixvouch-status/

# 2. Configure Nginx (:80) — update upstream server to 127.0.0.1:8080 & root to /var/www/pixvouch/frontend
sudo cp ../infra/nginx.conf /etc/nginx/nginx.conf
sudo nginx -t && sudo systemctl reload nginx

# 3. Configure Apache (:8081) — add "Listen 8081" to /etc/apache2/ports.conf
sudo a2enmod rewrite headers deflate
sudo cp ../infra/apache-vhost.conf /etc/apache2/sites-available/pixvouch-status.conf
sudo a2ensite pixvouch-status && sudo apache2ctl configtest && sudo systemctl reload apache2

# 4. Run MySQL 8 EXPLAIN ANALYZE indexing benchmark
mysql -u pixvouch -p pixvouch < ../infra/benchmark/explain_benchmark.sql
```

See [`docs/MYSQL_BENCHMARK.md`](docs/MYSQL_BENCHMARK.md) for the complete indexing analysis and result capture guide.

---

## Interview Architecture Highlights

- **Hibernate 6 `ddl-auto=validate` Safety**: Pairing `VARCHAR` + `CHECK` constraints in `V1__init_schema.sql` with `@Enumerated(EnumType.STRING)` + `@JdbcTypeCode(SqlTypes.VARCHAR)` (and `@JdbcTypeCode(SqlTypes.LONGVARCHAR)` + `columnDefinition = "TEXT"` for `TEXT` columns) prevents Hibernate 6.6 MySQL dialect validation failures.
- **Zero N+1 & Safe `open-in-view: false`**: Entities keep associations lazy and unidirectional (avoiding Hibernate's eager `@OneToOne(mappedBy)` trap), while repositories use `@EntityGraph` and batched `GROUP BY` / `IN` queries inside transactional service boundaries.
- **Security-Safe Caching**: `@Cacheable` sits inside `ProjectCacheService` *behind* `ProjectAccessPolicy` RBAC checks rather than on controller/entry methods, preventing unauthorized users from receiving cached data via cache-key collision, with targeted per-project `@CacheEvict` on writes.
- **Nginx `^~` Prefix Precedence & Upload Sizing**: Using `location ^~ /api/`, `location ^~ /swagger-ui`, and `location ^~ /v3/api-docs` ensures Swagger UI `.js`/`.css` files are never hijacked by the static-asset regex block, while `client_max_body_size 25M` aligns with Spring's multipart limit for dual 10 MB uploads.
- **Authenticated Binary Streaming in Vanilla JS**: Images and PDFs require Bearer JWT auth, so the frontend fetches them via `fetch()` with `Authorization: Bearer`, renders `URL.createObjectURL(blob)`, and revokes all active Object URLs on route transitions to prevent browser memory leaks.
- **MySQL B-Tree Leftmost-Prefix Indexing**: `idx_reviews_weekly (project_id, status, created_at)` places equality predicates before the range/sort column to enable backward index range scans, while `idx_pins_review_status (review_id, status)` supports covering index counts (`Using index`) during approval checks.

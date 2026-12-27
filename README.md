# PixVouch

Design-to-build visual QA, pixel-diff review, and client sign-off platform built with **Java 21**, **Spring Boot 3.4**, **Spring Security 6 (JWT)**, **Spring Data JPA**, **Flyway**, and **MySQL 8**.

## Repository Structure

```text
pixvouch/
├── backend/              # Java 21 + Spring Boot 3.4 REST API
├── frontend/             # HTML5, CSS3, Vanilla JS UI (upcoming milestone)
├── infra/                # Nginx, Apache, and Docker Compose configs (upcoming milestone)
├── docs/                 # Architecture diagrams, screenshots, EXPLAIN ANALYZE results
├── WEEKLY_REPORTS.md     # Weekly engineering progress log
└── README.md
```

## Milestone 1: Core Backend, Auth & Projects

Implemented in `backend/`:

- **Database Schema & Migrations**: Flyway `V1__init_schema.sql` with `spring.jpa.hibernate.ddl-auto=validate`
- **Authentication & Security**: Stateless JWT auth (JJWT), BCrypt password hashing, role-based access control (`DEVELOPER`, `MANAGER`, `CLIENT`)
- **Endpoints**:
  - `POST /api/v1/auth/register` — Register a user (`409` on duplicate email)
  - `POST /api/v1/auth/login` — Authenticate and receive a Bearer JWT + user role
  - `POST /api/v1/projects` — Create a project (`DEVELOPER`, `MANAGER` only; optional `clientId`)
  - `GET /api/v1/projects` — List projects scoped by role (`MANAGER`: all, `DEVELOPER`: owned, `CLIENT`: assigned)
  - `GET /api/v1/projects/{id}` — Retrieve project details with ownership/role checks
  - `PATCH /api/v1/projects/{id}` — Partially update a project (`MANAGER` or owning `DEVELOPER` only)
- **Error Handling**: Global `@RestControllerAdvice` returning consistent JSON error bodies (`timestamp`, `status`, `error`, `message`, `fieldErrors`)
- **API Docs**: Swagger UI at `/swagger-ui.html` with Bearer JWT Authorize support

## Running Locally

### Prerequisites

- Java 21
- Maven 3.9+
- MySQL 8 (for running the application; not required for unit tests)

### Environment Variables

All settings have local development defaults in `backend/src/main/resources/application.yml`:

| Variable | Default | Description |
| --- | --- | --- |
| `DB_URL` | `jdbc:mysql://localhost:3306/pixvouch?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC` | MySQL 8 JDBC URL |
| `DB_USERNAME` | `pixvouch` | MySQL username |
| `DB_PASSWORD` | `pixvouch` | MySQL password |
| `JWT_SECRET` | Dev fallback (>= 32 chars) | HS256 signing secret (at least 32 UTF-8 bytes) |
| `JWT_EXPIRATION_MS` | `86400000` | JWT validity duration in milliseconds (24h) |
| `SERVER_PORT` | `8080` | HTTP server port |

### Run Unit Tests

```bash
cd backend
mvn test
```

### Run the Application

Create the `pixvouch` database in MySQL 8 first, then start Spring Boot:

```bash
cd backend
mvn spring-boot:run
```

Open Swagger UI at `http://localhost:8080/swagger-ui.html`.

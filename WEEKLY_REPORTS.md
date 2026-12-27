# PixVouch Weekly Engineering Reports

## Week 1 — Milestone 1: Repository Setup, Schema & Core Auth/Project API

### Completed
- Initialized clean multi-folder repository structure (`backend/`, `frontend/`, `infra/`, `docs/`).
- Locked in MySQL 8 Flyway schema (`V1__init_schema.sql`) covering `users`, `projects`, `design_reviews`, `feedback_pins`, `approvals`, and `weekly_reports` with composite indexes, percentage coordinates (`DECIMAL(5,2)`), `client_id` scoping, `version_number` tracking, and `VARCHAR` + `CHECK` constraints for Hibernate `ddl-auto=validate` compatibility.
- Built Milestone 1 Spring Boot 3.4 / Java 21 REST API with:
  - Stateless Spring Security 6 + JJWT filter chain and BCrypt password hashing.
  - Immutable Java `record` DTOs with Bean Validation (`@Valid`).
  - Role- and ownership-scoped `ProjectService` (`DEVELOPER`, `MANAGER`, `CLIENT`).
  - Global `@RestControllerAdvice` consistent JSON error payloads and Swagger UI Bearer JWT configuration.
  - JUnit 5 + Mockito unit test suite for `AuthService` and `ProjectService`.

### Next Up
- Manually test all Milestone 1 endpoints in Swagger UI against local MySQL 8.
- Proceed to Milestone 2 (design review image uploads and pixel-diff comparison).

# QueueWise

> **Smart Queue & Token Management Platform** — a production-grade Spring Boot backend that powers token-based queues for clinics, banks, salons, colleges, government offices, and any service counter where customers wait their turn.

[![Java](https://img.shields.io/badge/Java-17-007396?logo=openjdk&logoColor=white)](https://www.oracle.com/java/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3.4-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-14%2B-4169E1?logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![JWT](https://img.shields.io/badge/Auth-JWT-000000?logo=jsonwebtokens&logoColor=white)](https://jwt.io/)
[![License](https://img.shields.io/badge/License-MIT-blue)](#license)
[![Build](https://img.shields.io/badge/Build-Maven-C71A36?logo=apachemaven&logoColor=white)](https://maven.apache.org/)

---

## Table of Contents
- [Overview](#overview)
- [Key Features](#key-features)
- [Tech Stack](#tech-stack)
- [Architecture](#architecture)
- [Data Model](#data-model)
- [Getting Started](#getting-started)
- [Configuration](#configuration)
- [Running the App](#running-the-app)
- [Bootstrapping the First Admin](#bootstrapping-the-first-admin)
- [API Reference](#api-reference)
- [Token Lifecycle](#token-lifecycle)
- [Security Model](#security-model)
- [Error Format](#error-format)
- [Project Structure](#project-structure)
- [Testing](#testing)
- [Roadmap](#roadmap)
- [Contributing](#contributing)
- [License](#license)

---

## Overview

**QueueWise** removes the chaos of physical waiting lines. Customers grab a digital token, see exactly how many people are ahead of them, and get a real-time ETA. Admins manage their counters from a single dashboard — calling the next token, marking it complete, or skipping no-shows — while every transition is captured in an append-only audit log for analytics.

The backend exposes a clean, fully-documented REST API secured by JWT and role-based access control. It is stateless, horizontally scalable, and ready to plug into any web or mobile client.

---

## Key Features

- **JWT Authentication** — stateless login with BCrypt-hashed passwords and signed tokens.
- **Role-Based Access Control** — `USER` and `ADMIN` roles enforced at both endpoint and method level.
- **Concurrency-Safe Token Issuance** — pessimistic row-locks guarantee unique token numbers under load.
- **Live Queue Position & ETA** — every read computes "people ahead" and estimated wait minutes on the fly.
- **Queue State Machine** — strict transitions: `WAITING → IN_PROGRESS → COMPLETED / SKIPPED / CANCELLED`.
- **Append-Only Audit Trail** — every status change recorded in `queue_logs` for analytics and compliance.
- **Real-Time Analytics** — per-counter and global dashboards with historical wait-time averages.
- **Auto-Generated API Docs** — Swagger UI with Bearer-token support out of the box.
- **Soft Activate/Deactivate** — disable a counter without losing its history.
- **Uniform Error Responses** — predictable JSON error shape across every endpoint.

---

## Tech Stack

| Layer | Technology |
|-------|------------|
| Language | Java 17 |
| Framework | Spring Boot 3.3.4 |
| Web | Spring Web MVC |
| Persistence | Spring Data JPA + Hibernate |
| Database | PostgreSQL 14+ |
| Security | Spring Security 6 + JJWT 0.12 |
| Validation | Jakarta Bean Validation |
| Boilerplate | Lombok |
| API Docs | springdoc-openapi (Swagger UI) |
| Build | Maven |
| Testing | JUnit 5, Mockito, Spring Security Test |

---

## Architecture

QueueWise follows a classic **layered architecture**. Each layer has a single responsibility, dependencies point in one direction (top to bottom), and every layer is independently testable.

```
┌────────────────────────────────────────────────────────────────┐
│                    Client (Web / Mobile / Postman)              │
└────────────────────────────────┬───────────────────────────────┘
                                 │ HTTPS + Bearer JWT
┌────────────────────────────────▼───────────────────────────────┐
│  JwtAuthenticationFilter   →   SecurityContextHolder            │
└────────────────────────────────┬───────────────────────────────┘
                                 │
┌────────────────────────────────▼───────────────────────────────┐
│  Controllers  ─  HTTP layer (validation, status codes, DTOs)    │
├────────────────────────────────────────────────────────────────┤
│  Services     ─  Business rules, transactions, state machine    │
├────────────────────────────────────────────────────────────────┤
│  Repositories ─  Spring Data JPA, derived & JPQL queries        │
├────────────────────────────────────────────────────────────────┤
│  Entities     ─  @Entity classes mapped to PostgreSQL tables    │
└────────────────────────────────────────────────────────────────┘
                                 │
                          ┌──────▼──────┐
                          │ PostgreSQL  │
                          └─────────────┘
```

Cross-cutting modules:

- **`security/`** — JWT filter, `UserDetailsService`, current-user provider.
- **`config/`** — `SecurityConfig`, `OpenApiConfig`.
- **`exception/`** — custom exceptions and a global `@RestControllerAdvice` that returns uniform JSON errors.
- **`util/`** — `JwtUtil` for token signing/parsing.
- **`dto/`** — request/response shapes (never expose entities directly).

---

## Data Model

```
┌──────────┐         ┌──────────────────┐         ┌──────────────────┐
│  users   │ 1   * │  tokens          │ *   1 │  service_counters │
├──────────┤◄────────┤──────────────────│────────►├──────────────────│
│ id (PK)  │         │ id (PK)          │         │ id (PK)          │
│ name     │         │ token_number     │         │ name (unique)    │
│ email    │         │ user_id (FK)     │         │ description      │
│ password │         │ service_counter_ │         │ token_prefix     │
│ role     │         │   id (FK)        │         │ avg_service_time │
│ created  │         │ status           │         │ active           │
└──────────┘         │ created_at       │         │ next_token_seq   │
                     │ called_at        │         │ created_at       │
                     │ finished_at      │         │ updated_at       │
                     └──────────────────┘         └──────────────────┘
                              ▲
                              │
                     ┌──────────────────┐
                     │  queue_logs      │   (append-only audit)
                     │──────────────────│
                     │ id (PK)          │
                     │ token_id (FK)    │
                     │ counter_id (FK)  │
                     │ actor_id (FK)    │
                     │ event_type       │
                     │ from_status      │
                     │ to_status        │
                     │ event_time       │
                     └──────────────────┘
```

---

## Getting Started

### Prerequisites

| Tool | Version | Check |
|------|---------|-------|
| JDK | 17+ | `java -version` |
| Maven | 3.8+ | `mvn -version` |
| PostgreSQL | 14+ | `psql --version` |

### One-Time Setup

```bash
# 1. Start PostgreSQL (macOS / Homebrew)
brew services start postgresql@16

# 2. Create the database
createdb queuewise_db

# 3. Clone & enter the project
git clone <your-repo-url> queuewise-backend
cd queuewise-backend
```

---

## Configuration

All configuration lives in `src/main/resources/application.properties`. Sensitive values are read from environment variables with sensible defaults.

| Property | Env Var | Default | Description |
|----------|---------|---------|-------------|
| `server.port` | — | `8080` | HTTP port |
| `server.servlet.context-path` | — | `/api` | URL prefix for every endpoint |
| `spring.datasource.url` | — | `jdbc:postgresql://localhost:5432/queuewise_db` | JDBC URL |
| `spring.datasource.username` | `DB_USER` | system user | DB username |
| `spring.datasource.password` | `DB_PASSWORD` | empty | DB password |
| `app.jwt.secret` | — | placeholder | **Override in production!** ≥ 32 chars |
| `app.jwt.expiration-ms` | — | `86400000` (24 h) | JWT lifetime |
| `spring.jpa.hibernate.ddl-auto` | — | `update` | Use `validate` + Flyway in prod |

Export overrides before running:

```bash
export DB_USER=postgres
export DB_PASSWORD=secret
```

---

## Running the App

```bash
mvn spring-boot:run
```

| Resource | URL |
|----------|-----|
| API base | http://localhost:8080/api |
| Swagger UI | http://localhost:8080/api/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/api/v3/api-docs |

### Quick Smoke Test

```bash
# 1. Sign up
curl -X POST http://localhost:8080/api/auth/signup \
  -H "Content-Type: application/json" \
  -d '{"name":"Alex","email":"alex@example.com","password":"secret123"}'

# 2. Capture the returned JWT and call a protected endpoint
TOKEN="<paste-jwt-here>"
curl http://localhost:8080/api/services -H "Authorization: Bearer $TOKEN"
```

---

## Bootstrapping the First Admin

There's no "create admin" endpoint — every signup starts as `USER`. Promote the first admin manually:

```bash
psql queuewise_db -c "UPDATE users SET role = 'ADMIN' WHERE email = 'you@example.com';"
```

Then log in again to get a fresh JWT carrying the new role. After that, this admin can promote others via `PATCH /api/users/{id}/promote`.

---

## API Reference

> All non-auth endpoints require an `Authorization: Bearer <jwt>` header.

### Authentication

| Method | URL | Auth | Description |
|--------|-----|------|-------------|
| POST | `/api/auth/signup` | public | Register a new user (role `USER`) |
| POST | `/api/auth/login` | public | Get a JWT |

### Service Counters

| Method | URL | Auth | Description |
|--------|-----|------|-------------|
| POST | `/api/services` | ADMIN | Create a counter |
| GET | `/api/services` | auth | List active counters |
| GET | `/api/services/all` | ADMIN | List every counter (incl. inactive) |
| GET | `/api/services/{id}` | auth | Get one counter |
| PUT | `/api/services/{id}` | ADMIN | Update a counter |
| PATCH | `/api/services/{id}/activate` | ADMIN | Re-enable |
| PATCH | `/api/services/{id}/deactivate` | ADMIN | Disable (soft) |

### Tokens

| Method | URL | Auth | Description |
|--------|-----|------|-------------|
| POST | `/api/tokens` | auth | Issue a token at a counter |
| GET | `/api/tokens/{id}` | auth | Get one token (with ETA) |
| GET | `/api/tokens/me` | auth | My token history |
| GET | `/api/tokens/queue/{counterId}` | ADMIN | Live WAITING queue |
| PATCH | `/api/tokens/{id}/cancel` | owner / ADMIN | Cancel a WAITING token |

### Queue Operations (admin)

| Method | URL | Description |
|--------|-----|-------------|
| POST | `/api/queue/{counterId}/next` | Call oldest WAITING → IN_PROGRESS |
| POST | `/api/queue/{counterId}/complete` | Mark IN_PROGRESS → COMPLETED |
| POST | `/api/queue/{counterId}/skip` | Mark IN_PROGRESS → SKIPPED |

### Users

| Method | URL | Auth | Description |
|--------|-----|------|-------------|
| PATCH | `/api/users/{id}/promote` | ADMIN | Promote a user to ADMIN |

### Analytics

| Method | URL | Auth | Description |
|--------|-----|------|-------------|
| GET | `/api/analytics` | ADMIN | Global summary + per-counter breakdown |
| GET | `/api/analytics/counter/{id}` | auth | One counter's snapshot |

---

## Token Lifecycle

```
              issue                call next             complete
   ┌────────┐──────►┌─────────┐────────────►┌────────────┐──────►┌───────────┐
   │ (none) │       │ WAITING │             │ IN_PROGRESS │      │ COMPLETED │
   └────────┘       └────┬────┘             └──────┬──────┘      └───────────┘
                         │                          │
                         │ user/admin cancels       │ admin skips
                         ▼                          ▼
                    ┌───────────┐              ┌─────────┐
                    │ CANCELLED │              │ SKIPPED │
                    └───────────┘              └─────────┘
```

`COMPLETED`, `CANCELLED`, and `SKIPPED` are **terminal** states — no further transitions allowed.

---

## Security Model

1. **Signup / Login** → server returns a signed JWT (HS256) containing `sub` (email) and `role` claim.
2. Client sends `Authorization: Bearer <jwt>` on every subsequent request.
3. `JwtAuthenticationFilter` extracts the token, verifies signature & expiration, loads the user, and seeds the `SecurityContext`.
4. `@PreAuthorize("hasRole('ADMIN')")` on controllers enforces role checks at method entry.
5. Passwords are hashed with **BCrypt** (random salt per password).
6. CSRF is disabled (we are stateless); sessions are `STATELESS`.

---

## Error Format

Every error response shares this JSON shape:

```json
{
  "timestamp": "2026-06-07T12:34:56.789Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Email is already registered",
  "path": "/api/auth/signup",
  "details": ["email: Email must be valid"]
}
```

| HTTP | Meaning |
|------|---------|
| 400 | Validation failure or business-rule violation |
| 401 | Missing / invalid JWT |
| 403 | Authenticated but lacks required role |
| 404 | Resource not found |
| 500 | Unexpected server error |

---

## Project Structure

```
src/main/java/com/queuewise/app
├── QueueWiseBackendApplication.java   # @SpringBootApplication entry point
├── controller/    # @RestController classes — HTTP layer
├── service/       # @Service classes — business logic & transactions
├── repository/    # Spring Data JPA interfaces
├── entity/        # @Entity classes & enums (Role, TokenStatus)
├── dto/           # Request / response shapes
├── security/      # JWT filter, UserDetailsService, current-user helper
├── config/        # SecurityConfig, OpenApiConfig
├── exception/     # Custom exceptions + global handler
└── util/          # JwtUtil
```

---

## Testing

```bash
mvn test
```

Test dependencies (JUnit 5, Mockito, Spring Security Test) are pre-configured. Recommended split:

- **Unit tests** for services with mocked repositories.
- **Slice tests** (`@WebMvcTest`, `@DataJpaTest`) for controllers and repositories.
- **Integration tests** (`@SpringBootTest` + Testcontainers Postgres) for end-to-end flows.

---

## Roadmap

- [ ] WebSocket / SSE push for live queue updates
- [ ] Email / SMS notifications when "you are next"
- [ ] Refresh-token rotation
- [ ] Flyway migrations (replace `ddl-auto=update`)
- [ ] Rate limiting on auth endpoints
- [ ] Multi-tenant support (organizations)
- [ ] Docker Compose for local Postgres
- [ ] CI pipeline (GitHub Actions) with coverage

---

## Contributing

1. Fork → create a feature branch (`feat/<short-name>`).
2. Write tests for new behavior.
3. Run `mvn verify` before pushing.
4. Open a pull request with a clear description.

---

## License

Released under the [MIT License](LICENSE). See the `LICENSE` file for the full text.

---

## Author

Built with care by **Mokshavi Aluka** — questions / feedback welcome.

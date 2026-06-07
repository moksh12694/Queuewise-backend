# QueueWise — Code Walkthrough

A deep, file-by-file tour of the backend. Use it as a personal reference when revisiting the project. Every layer is explained with **what it is, why it exists, and how it plugs into the rest**.

---

## Table of Contents

1. [Big-Picture Mental Model](#1-big-picture-mental-model)
2. [Entry Point & Configuration](#2-entry-point--configuration)
3. [Domain Layer — Entities & Enums](#3-domain-layer--entities--enums)
4. [DTO Layer — Request & Response Shapes](#4-dto-layer--request--response-shapes)
5. [Repository Layer — Data Access](#5-repository-layer--data-access)
6. [Security Layer](#6-security-layer)
7. [Service Layer — Business Logic](#7-service-layer--business-logic)
8. [Controller Layer — HTTP Endpoints](#8-controller-layer--http-endpoints)
9. [Exception Handling](#9-exception-handling)
10. [End-to-End Request Flows](#10-end-to-end-request-flows)
11. [Concurrency & Transactional Semantics](#11-concurrency--transactional-semantics)
12. [Glossary of Spring Annotations](#12-glossary-of-spring-annotations)

---

## 1. Big-Picture Mental Model

QueueWise is a **stateless REST API**. There are three core domain concepts:

| Concept | Plain English |
|---------|---------------|
| **User** | A person who logs in. Either a regular `USER` (customer) or an `ADMIN` (staff). |
| **ServiceCounter** | A queue/desk that issues tokens. Examples: "Dr. Smith — General", "Cash Counter 1". |
| **Token** | A spot in a queue. A `User` issues a `Token` at a `ServiceCounter`. The `Token` walks through a state machine until it's served. |

Every request follows the same shape:

```
HTTP request
   │
   ├─► JwtAuthenticationFilter   (verifies token, sets current user)
   │
   ├─► Spring Security checks    (URL- and method-level role rules)
   │
   ├─► Controller                (parses DTO, validates, delegates)
   │
   ├─► Service                   (business rules, transactions)
   │
   ├─► Repository                (SQL via JPA)
   │
   ▼
PostgreSQL
```

All errors funnel through a single `GlobalExceptionHandler` so clients always see the same JSON shape.

---

## 2. Entry Point & Configuration

### 2.1 `QueueWiseBackendApplication.java`

```java
@SpringBootApplication
public class QueueWiseBackendApplication {
    public static void main(String[] args) {
        SpringApplication.run(QueueWiseBackendApplication.class, args);
    }
}
```

`@SpringBootApplication` bundles three annotations:

1. **`@Configuration`** — this class can define `@Bean`s.
2. **`@EnableAutoConfiguration`** — Spring Boot inspects the classpath and wires up sensible defaults (Tomcat, JPA DataSource, etc.).
3. **`@ComponentScan`** — scans this package and sub-packages, registering anything annotated with `@Component / @Service / @Repository / @Controller`.

`SpringApplication.run` boots the embedded Tomcat, reads `application.properties`, creates the bean container, and blocks until the JVM is killed.

### 2.2 `application.properties`

Centralises all environment-dependent config:

- **Server** — port `8080`, all endpoints prefixed with `/api`.
- **Database** — JDBC URL, username/password (overridable via `DB_USER` / `DB_PASSWORD` env vars).
- **JPA / Hibernate** — `ddl-auto=update` auto-creates missing tables (dev only). `show-sql=true` echoes every query to the console.
- **JWT** — secret key and expiration window (24 h default).
- **Swagger** — paths for OpenAPI JSON and Swagger UI.

### 2.3 `pom.xml`

Maven build descriptor. Pulls in:

- `spring-boot-starter-web` → REST + embedded Tomcat
- `spring-boot-starter-data-jpa` → Hibernate, EntityManager
- `spring-boot-starter-security` → filter chain, `PasswordEncoder`, `AuthenticationManager`
- `spring-boot-starter-validation` → Bean Validation (`@NotBlank` etc.)
- `postgresql` → JDBC driver
- `lombok` → reduces boilerplate
- `jjwt-api / -impl / -jackson` → JSON Web Token library
- `springdoc-openapi-starter-webmvc-ui` → Swagger UI at `/api/swagger-ui.html`

### 2.4 `config/SecurityConfig.java`

This is the single source of truth for **how Spring Security treats every request**.

Key decisions:

- **`@EnableMethodSecurity`** activates `@PreAuthorize("hasRole('ADMIN')")`.
- **CSRF disabled** — CSRF protects browser sessions; JWT APIs are stateless.
- **Session policy `STATELESS`** — Spring never creates an HTTP session.
- **Public endpoints** — `/auth/**` plus Swagger paths.
- **JwtAuthenticationFilter is registered before `UsernamePasswordAuthenticationFilter`** so by the time the chain reaches role checks, the `SecurityContext` is already populated.

Two extra beans:

- `passwordEncoder()` → returns a singleton `BCryptPasswordEncoder` used by signup and login.
- `authenticationManager()` → exposes Spring's built-in `AuthenticationManager` for `AuthService.login()`.

### 2.5 `config/OpenApiConfig.java`

Configures Swagger UI with a `bearerAuth` scheme so the **Authorize** button in `/swagger-ui.html` lets you paste a JWT, and every request from the UI then carries `Authorization: Bearer <token>`.

---

## 3. Domain Layer — Entities & Enums

JPA entities are plain Java classes annotated with `@Entity`. Hibernate maps each one to a database table. Lombok's `@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor` removes the boilerplate.

### 3.1 `entity/User.java`

```
Column     | Type      | Notes
-----------+-----------+--------------------------------------
id         | BIGINT PK | auto-generated
name       | VARCHAR   | NOT NULL
email      | VARCHAR   | NOT NULL, UNIQUE
password   | VARCHAR   | NOT NULL, BCrypt hash (never plain)
role       | VARCHAR   | ENUM stored as STRING ('USER'/'ADMIN')
created_at | TIMESTAMP | set in @PrePersist
```

`@Table(name = "users")` — `user` is a reserved keyword in Postgres, so the explicit name avoids collisions.

`@PrePersist onCreate()` runs once, just before the first INSERT, and stamps `createdAt`. The caller never has to set it.

### 3.2 `entity/Role.java`

```java
public enum Role { USER, ADMIN }
```

Stored as a string (not an ordinal int) thanks to `@Enumerated(EnumType.STRING)` on the field — safer because reordering enum constants won't silently break existing rows.

### 3.3 `entity/ServiceCounter.java`

Represents a queue/desk. Important fields:

- `tokenPrefix` — short string ("A", "DR1") used to build human-friendly token numbers like `A001`.
- `avgServiceTimeMinutes` — used to compute ETA: `peopleAhead * avgServiceTimeMinutes`.
- `active` — soft on/off switch; inactive counters cannot issue new tokens.
- `nextTokenSequence` — monotonically increasing counter. Token issuance reads-and-increments this under a **pessimistic lock** (see §11).

Two lifecycle callbacks:

- `@PrePersist onCreate()` — sets `createdAt` and `updatedAt`.
- `@PreUpdate onUpdate()` — refreshes `updatedAt` on every change.

### 3.4 `entity/Token.java`

A single position in a queue. Relationships:

- `@ManyToOne(User)` — every token belongs to one user.
- `@ManyToOne(ServiceCounter)` — every token belongs to one counter.

Both use `fetch = LAZY` so listing tokens doesn't drag along full `User` / `ServiceCounter` graphs.

Database-level safety nets:

- `@UniqueConstraint` on `(service_counter_id, token_number)` — no two tokens at the same counter share a number, even if the in-memory sequence is somehow bypassed.
- `@Index` on `(service_counter_id, status)` — fast queue-state queries.
- `@Index` on `(user_id)` — fast "my tokens" listing.

Timestamp fields:

- `createdAt` — set in `@PrePersist`.
- `calledAt` — set when status moves to `IN_PROGRESS`.
- `finishedAt` — set when status moves to a terminal state.

### 3.5 `entity/TokenStatus.java`

```
WAITING ──► IN_PROGRESS ──► COMPLETED / SKIPPED
            │
            └► CANCELLED (also reachable directly from WAITING)
```

The terminal states (`COMPLETED`, `CANCELLED`, `SKIPPED`) are enforced in `QueueService` and `TokenService` — try to "complete" a `WAITING` token and you get a 400.

### 3.6 `entity/QueueLog.java`

**Append-only audit log**. One row per state transition:

```
token_id | counter_id | actor_id | event_type | from_status | to_status | event_time
```

- `actor` may be `null` for system-triggered events.
- Two composite indexes — `(counter_id, event_time)` for "what happened at this counter today" queries, and `(token_id)` for "history of this specific token".

No `@PreUpdate` — rows are written once and never modified.

---

## 4. DTO Layer — Request & Response Shapes

Why DTOs (Data Transfer Objects)?

1. **Decoupling** — internal entities can change without breaking the API contract.
2. **Hiding sensitive fields** — `AuthResponse` never includes the password hash.
3. **Validation** — `@NotBlank`, `@Email`, `@Size`, `@Pattern` etc. only make sense on incoming shapes.
4. **Derived fields** — `TokenResponse.peopleAhead` is computed at read time and lives only on the DTO.

### 4.1 Request DTOs

- **`SignupRequest`** — `name`, `email`, `password`. New signups always become `USER`; the role is intentionally not accepted from clients.
- **`LoginRequest`** — `email`, `password`.
- **`TokenGenerateRequest`** — just `serviceCounterId`. The server picks the number, status, and timestamps.
- **`ServiceCounterRequest`** — used for POST and PUT. `tokenPrefix` is regex-validated (`^[A-Z0-9]{1,10}$`). Service time bounded `[1, 600]` minutes.

### 4.2 Response DTOs

- **`AuthResponse`** — JWT + minimal user info (id, name, email, role).
- **`TokenResponse`** — full token plus derived `peopleAhead` and `estimatedWaitMinutes`.
- **`ServiceCounterResponse`** — public view of a counter; deliberately omits `nextTokenSequence`.
- **`CounterAnalytics` / `GlobalAnalytics`** — analytics snapshots.

---

## 5. Repository Layer — Data Access

Spring Data JPA generates implementations of these interfaces at runtime. You get `save`, `findById`, `findAll`, `deleteById`, `count`, `existsById` for free.

### 5.1 `UserRepository`

Two derived queries:

- `findByEmail(String) : Optional<User>` — used by login & current-user lookup.
- `existsByEmail(String) : boolean` — used by signup to reject duplicates.

### 5.2 `ServiceCounterRepository`

- `findByActiveTrue()` — what regular users see in the picker.
- `existsByName(name)` — uniqueness on create.
- `existsByNameAndIdNot(name, id)` — uniqueness on update *excluding the current row* (so updating without changing the name doesn't conflict with itself).

### 5.3 `TokenRepository`

The richest repository. Mix of **derived methods** (parsed from the name) and **explicit `@Query` JPQL**:

- `findByUserIdOrderByCreatedAtDesc(userId)` — my tokens, newest first.
- `countByServiceCounterIdAndStatus(counter, status)` — used heavily by analytics.
- `countPeopleAhead(counterId, myCreatedAt)` — JPQL — counts `WAITING` tokens at the same counter created before mine. Drives the live ETA.
- `findNextWaiting(counterId)` — JPQL — returns oldest `WAITING` token first. The service grabs `.findFirst()`.
- `findFirstByServiceCounterIdAndStatus(...)` — returns the single `IN_PROGRESS` token at a counter (if any).
- `avgWaitSecondsForCounter(counterId)` — **native SQL** (uses Postgres `EXTRACT(EPOCH FROM ...)`) to compute historical wait time.

### 5.4 `QueueLogRepository`

A single derived method, `findByServiceCounterIdOrderByEventTimeDesc`, for browsing a counter's audit trail.

---

## 6. Security Layer

This is the most subtle part of the codebase. Three classes work together to make JWT auth transparent to the rest of the app.

### 6.1 `util/JwtUtil.java`

A `@Component` that owns **everything JWT-related** — signing, parsing, validating.

- Reads `app.jwt.secret` and `app.jwt.expiration-ms` via `@Value` constructor injection.
- Builds an HMAC-SHA256 `SecretKey` from the secret string.
- `generateToken(email, role)` — builds a JWT with:
  - `sub` = email
  - custom claim `role` = "USER" / "ADMIN"
  - `iat` = now
  - `exp` = now + 24 h
- `extractEmail(token)` / `extractRole(token)` — parse a token and pull a claim. Parsing verifies the signature; tampering throws.
- `isTokenValid(token, expectedEmail)` — combines email match + not-expired into a simple boolean. Any exception (signature mismatch, malformed, expired) → returns `false`.

### 6.2 `security/CustomUserDetailsService.java`

Spring Security's authentication flow needs a `UserDetailsService` that, given a "username" (we use email), returns a `UserDetails`. Our implementation:

1. Looks up the `User` by email.
2. Builds a Spring `User` (`UserDetails`) with:
   - the email as the username
   - the **already-hashed** password (Spring will compare its own BCrypt of the supplied password against this hash)
   - a single `GrantedAuthority` named `"ROLE_" + role` (the `ROLE_` prefix is what `hasRole("ADMIN")` expects).

### 6.3 `security/JwtAuthenticationFilter.java`

Extends `OncePerRequestFilter` — Spring guarantees it runs at most once per request.

Step-by-step for every incoming request:

1. Read `Authorization` header. If missing or doesn't start with `"Bearer "`, skip to the next filter — downstream rules will reject the request if the endpoint requires auth.
2. Strip `"Bearer "` to get the raw JWT.
3. Try `jwtUtil.extractEmail(jwt)`. If the token is malformed, fall through silently.
4. If we extracted an email **and** the `SecurityContext` doesn't already hold an `Authentication`:
   - Load the user via `CustomUserDetailsService.loadUserByUsername(email)`.
   - Call `jwtUtil.isTokenValid(jwt, userDetails.getUsername())`.
   - On success, build a `UsernamePasswordAuthenticationToken` populated with the user's authorities, attach request metadata, and put it in `SecurityContextHolder`.
5. Continue the chain.

After this filter, the rest of Spring Security treats the request as **logged in as that user with those roles**.

### 6.4 `security/AuthenticatedUserProvider.java`

Service-layer helper: "give me the `User` entity for whoever is making this request". Reads the `Authentication` out of `SecurityContextHolder`, grabs the email/principal, and looks up the `User`. `TokenService` uses it to tag new tokens with the issuer.

---

## 7. Service Layer — Business Logic

Services are where **rules** live. Controllers stay thin; repositories stay dumb. Anything more sophisticated than CRUD belongs here.

### 7.1 `service/AuthService.java`

**Signup** (`@Transactional`):
1. Reject duplicate email.
2. Hash password with BCrypt.
3. Save `User` with `role = USER`.
4. Generate a JWT — caller is immediately logged in.

**Login** (no `@Transactional` — read only):
1. Delegate to Spring's `AuthenticationManager.authenticate(...)`. Internally this calls `CustomUserDetailsService.loadUserByUsername(email)` and uses the `PasswordEncoder` to compare hashes. Wrong password → `BadCredentialsException` (caught by `GlobalExceptionHandler` → 401).
2. Look up the user, generate a JWT, return it.

### 7.2 `service/ServiceCounterService.java`

CRUD plus business rules:

- **Create** — rejects duplicate names. Initialises `active=true` and `nextTokenSequence=1`.
- **List active** — used by customers. **List all** — admin only (exposed via the controller).
- **Update** — name uniqueness check uses `existsByNameAndIdNot` to ignore the current row.
- **Activate / Deactivate** — soft toggle; preserves history.

The `findOrThrow(id)` helper is **package-private** so other services (e.g., `TokenService`) could fetch the entity with a uniform 404 message.

### 7.3 `service/TokenService.java`

This is the most concurrency-sensitive class.

**Generate** (`@Transactional`):

```java
ServiceCounter counter = entityManager.find(
    ServiceCounter.class,
    counterId,
    LockModeType.PESSIMISTIC_WRITE);   // ⬅ row-level lock
```

Why a pessimistic lock?
Two clients hitting `POST /api/tokens` at the exact same moment could each read `nextTokenSequence=7` and both save a token numbered "A007". The `@UniqueConstraint` on `(service_counter_id, token_number)` would catch one of them (DB-level safety net), but you'd see a constraint-violation exception leaking to the client. The lock **serialises issuance per counter** so only one transaction reads/increments the sequence at a time.

The flow:
1. Acquire pessimistic write lock on the `ServiceCounter` row.
2. Validate the counter exists and is active.
3. Read `nextTokenSequence`, format it as `<prefix><3-digit-number>` (e.g. `A007`).
4. Increment the sequence.
5. Save a new `Token` with status `WAITING`.
6. Return a `TokenResponse` (with `peopleAhead = 0` and `eta = 0` because the user just joined the tail).

**`toResponse(Token)`** is intentionally public so `QueueService` can reuse it after a state transition. It computes `peopleAhead` and `etaMinutes` only for `WAITING` tokens (other statuses don't have meaningful ETA).

**Cancel** (`@Transactional`):
- Only the token owner or an `ADMIN` may cancel.
- Only `WAITING` tokens may be cancelled — once you're being served, you have to finish (or be skipped).
- Sets status `CANCELLED` and stamps `finishedAt`.

### 7.4 `service/QueueService.java`

Implements the **admin-side queue state machine**.

**callNext**:
1. Verify no token is currently `IN_PROGRESS` at this counter (must finish/skip the current one first).
2. Find the oldest `WAITING` token. If none → 400.
3. Transition to `IN_PROGRESS`, stamp `calledAt`.
4. Write a `QueueLog` row with `event_type = "CALLED"`, `from = WAITING`, `to = IN_PROGRESS`.

**complete / skip**:
1. Look up the single `IN_PROGRESS` token. Missing → 400.
2. Transition to terminal status; stamp `finishedAt`.
3. Write a `QueueLog` row.

The `log(...)` helper is interesting: it tries to fetch the current admin via `AuthenticatedUserProvider`, but **swallows any exception**. This makes the same code reusable for hypothetical system-triggered events (e.g., a scheduler) where no admin is logged in.

### 7.5 `service/AnalyticsService.java`

`@Transactional(readOnly = true)` lets Hibernate skip dirty-checking — a small but meaningful perf win for read-heavy analytics.

**For a single counter**, count tokens by each status, query the historical average wait time (`avgWaitSecondsForCounter` — native SQL), and compute the current estimated wait (`waiting × avgServiceTimeMinutes`).

**Global** is just per-counter for every counter, plus a few sums.

---

## 8. Controller Layer — HTTP Endpoints

Controllers do four things, no more:

1. Bind the request (URL, headers, body).
2. Validate (`@Valid`).
3. Delegate to a service.
4. Wrap the service's return in a `ResponseEntity` with the right status code.

### 8.1 `controller/AuthController.java`

`POST /auth/signup` → 201 Created with JWT.
`POST /auth/login` → 200 OK with JWT.

Both are `permitAll()` in `SecurityConfig`.

### 8.2 `controller/UserController.java`

A single admin-only endpoint: `PATCH /users/{id}/promote`. Bumps a user's role to `ADMIN`. Solves the chicken-and-egg problem after the first admin is created via SQL.

### 8.3 `controller/ServiceCounterController.java`

Class-level `@RequestMapping("/services")` plus method-level `@PreAuthorize("hasRole('ADMIN')")` on the mutating endpoints.

### 8.4 `controller/TokenController.java`

- `POST /tokens` — any authenticated user.
- `GET /tokens/queue/{counterId}` — admin only (live queue view).
- `PATCH /tokens/{id}/cancel` — auth required at HTTP layer; ownership check inside `TokenService`.

### 8.5 `controller/QueueController.java`

Class-level `@PreAuthorize("hasRole('ADMIN')")` — every method inherits the admin requirement.

### 8.6 `controller/AnalyticsController.java`

Global summary is admin-only; per-counter is open to any authenticated user.

---

## 9. Exception Handling

### 9.1 Custom exceptions

- `ResourceNotFoundException` → 404
- `BadRequestException` → 400

Both extend `RuntimeException` so services don't have to declare them in `throws` clauses.

### 9.2 `ApiError.java`

Uniform JSON shape every error response uses:

```json
{
  "timestamp": "...",
  "status": 400,
  "error": "Bad Request",
  "message": "Email is already registered",
  "path": "/api/auth/signup",
  "details": ["email: Email must be valid"]
}
```

### 9.3 `GlobalExceptionHandler.java`

A `@RestControllerAdvice` that maps every thrown exception to an `ApiError`:

| Exception | Status |
|-----------|--------|
| `ResourceNotFoundException` | 404 |
| `BadRequestException` | 400 |
| `MethodArgumentNotValidException` (failed `@Valid`) | 400 + per-field `details` |
| `BadCredentialsException`, `UsernameNotFoundException` | 401 |
| `AccessDeniedException` | 403 |
| Any other `Exception` | 500 (so stack traces never leak) |

---

## 10. End-to-End Request Flows

### 10.1 Signup

```
POST /api/auth/signup  { name, email, password }
    │
    ├─► AuthController.signup
    │       └─► @Valid SignupRequest  ── validation errors → 400 via handler
    │
    ├─► AuthService.signup (txn)
    │       ├─► userRepository.existsByEmail  ── duplicate → 400
    │       ├─► passwordEncoder.encode (BCrypt)
    │       ├─► userRepository.save  ── INSERT into users
    │       └─► jwtUtil.generateToken  ── HS256-signed JWT
    │
    └─► 201 Created  { token, userId, email, role }
```

### 10.2 Login

```
POST /api/auth/login  { email, password }
    │
    ├─► AuthController.login
    │
    ├─► AuthService.login
    │       ├─► authenticationManager.authenticate(email, password)
    │       │       └─► CustomUserDetailsService.loadUserByUsername(email)
    │       │       └─► PasswordEncoder.matches(rawPwd, storedHash)
    │       │            └─► wrong → BadCredentialsException → 401
    │       ├─► userRepository.findByEmail
    │       └─► jwtUtil.generateToken
    │
    └─► 200 OK  { token, ... }
```

### 10.3 Authenticated request (e.g. `GET /api/tokens/me`)

```
GET /api/tokens/me   Authorization: Bearer <jwt>
    │
    ├─► JwtAuthenticationFilter
    │       ├─► strip "Bearer "
    │       ├─► jwtUtil.extractEmail(jwt)
    │       ├─► userDetailsService.loadUserByUsername(email)
    │       ├─► jwtUtil.isTokenValid(jwt, email)
    │       └─► SecurityContextHolder ← UsernamePasswordAuthenticationToken
    │
    ├─► SecurityConfig — "anyRequest().authenticated()" ✓
    │
    ├─► TokenController.myTokens
    │       └─► TokenService.getMyTokens
    │               ├─► currentUser.getCurrentUser()  ── reads SecurityContext
    │               └─► tokenRepository.findByUserIdOrderByCreatedAtDesc
    │
    └─► 200 OK  [ {tokenNumber, status, peopleAhead, ...}, ... ]
```

### 10.4 Token generation under contention

```
Client A:                              Client B:
POST /api/tokens {counterId:1}        POST /api/tokens {counterId:1}
    │                                       │
    ├─► TokenService.generate (txn)         ├─► TokenService.generate (txn)
    │   PESSIMISTIC_WRITE lock on row 1     │   waits on lock... ⏳
    │   reads sequence = 7                  │
    │   sets sequence = 8                   │
    │   INSERT token "A007"                 │
    │   commit → lock released ──────────►  │   acquires lock
    │                                       │   reads sequence = 8
    │                                       │   sets sequence = 9
    │                                       │   INSERT token "A008"
    │                                       │   commit
    ▼                                       ▼
201 "A007"                              201 "A008"
```

### 10.5 Call-next / complete cycle

```
1. admin POST /api/queue/1/next
       └─► QueueService.callNext
              ├─ no IN_PROGRESS at counter ✓
              ├─ findNextWaiting → "A007"
              ├─ "A007".status = IN_PROGRESS,  calledAt = now
              └─ QueueLog: CALLED  (from=WAITING, to=IN_PROGRESS)

2. admin POST /api/queue/1/complete
       └─► QueueService.complete
              ├─ currentInProgress → "A007"
              ├─ "A007".status = COMPLETED, finishedAt = now
              └─ QueueLog: COMPLETED (from=IN_PROGRESS, to=COMPLETED)
```

---

## 11. Concurrency & Transactional Semantics

### 11.1 `@Transactional`

Wraps the annotated method in a database transaction. Any unchecked exception triggers a rollback. Services use this so a half-finished operation never leaves partial data.

### 11.2 `@Transactional(readOnly = true)`

Hint to Hibernate to skip dirty-checking. Used in `AnalyticsService` because it never mutates anything.

### 11.3 Pessimistic locking on token issuance

```java
entityManager.find(ServiceCounter.class, id, LockModeType.PESSIMISTIC_WRITE);
```

Issues a `SELECT … FOR UPDATE` on the `service_counters` row. Concurrent token issuance at the *same* counter is serialised; different counters remain fully parallel.

### 11.4 Database-level safety net

Even if the application code is bypassed, the `@UniqueConstraint` on `(service_counter_id, token_number)` ensures the DB rejects duplicate token numbers. Belt and braces.

### 11.5 Hibernate dirty checking

In `ServiceCounterService.update`, the code calls `repository.save(counter)`. This isn't strictly necessary — because we're inside `@Transactional` and the entity is **managed**, Hibernate would auto-detect the changes and emit `UPDATE` on commit. The explicit `save()` is just more visible to readers.

---

## 12. Glossary of Spring Annotations

| Annotation | What it does |
|------------|--------------|
| `@SpringBootApplication` | Boot entry point. Composes `@Configuration` + `@EnableAutoConfiguration` + `@ComponentScan`. |
| `@Configuration` | This class defines beans. |
| `@Bean` | Method returns a singleton bean managed by Spring. |
| `@Component` | Generic Spring bean. |
| `@Service` | Same as `@Component`, semantically marks a service. |
| `@Repository` | Same as `@Component`, semantically marks a data-access class. Also enables JPA exception translation. |
| `@RestController` | `@Controller` + `@ResponseBody` — every return value is serialized to JSON. |
| `@RequestMapping("/path")` | Common URL prefix at class or method level. |
| `@GetMapping / @PostMapping / @PatchMapping / @PutMapping / @DeleteMapping` | HTTP verb shortcuts. |
| `@RequestBody` | Bind the request body JSON to a Java object. |
| `@PathVariable` | Bind a `{id}` segment of the URL. |
| `@RequestParam` | Bind a query-string parameter. |
| `@Valid` | Run Bean Validation on the annotated parameter. |
| `@Entity / @Table / @Column / @Id / @GeneratedValue` | JPA mapping. |
| `@ManyToOne / @OneToMany / @JoinColumn` | JPA relationships. |
| `@PrePersist / @PreUpdate` | JPA lifecycle callbacks (run inside Hibernate). |
| `@Transactional` | Wrap the method in a DB transaction. |
| `@PreAuthorize` | Method-level role check evaluated before the method runs. |
| `@EnableMethodSecurity` | Turns on `@PreAuthorize` support. |
| `@RestControllerAdvice` | Cross-cutting exception handling for controllers. |
| `@ExceptionHandler(X.class)` | Maps an exception to a handler method. |
| `@Value("${...}")` | Inject a property from `application.properties`. |
| `@RequiredArgsConstructor` (Lombok) | Generates a constructor for every `final` field. |
| `@Builder` (Lombok) | Generates a fluent builder API. |
| `@Slf4j` (Lombok) | Adds a `private static final Logger log = ...` to the class. |

---

## Closing Notes

The codebase is intentionally small but covers the patterns you'll keep meeting in real Spring Boot applications:

- **Layered architecture** with strict downstream dependencies.
- **Stateless JWT auth** with role-based access control.
- **DTO ↔ entity separation** so the API surface is decoupled from the persistence model.
- **Transactional boundaries** drawn at the service layer.
- **Concurrency safety** via row-level locks plus DB constraints as a safety net.
- **Uniform error handling** through a single `@RestControllerAdvice`.

When you come back to this project, start at `SecurityConfig` and `JwtAuthenticationFilter` (they shape every request), then read one full vertical slice — for example: `TokenController → TokenService → TokenRepository → Token entity`. Everything else is a variation on that pattern.

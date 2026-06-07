# QueueWise — Interview Questions & Answers

A comprehensive bank of interview questions covering this project, organized from high-level overviews to deep-dive technical drilldowns. Each section includes the *kind of follow-ups* an interviewer is likely to ask, and detailed reference answers grounded in the actual codebase.

---

## Table of Contents

1. [Project Overview & Motivation](#1-project-overview--motivation)
2. [Architecture & Design](#2-architecture--design)
3. [Domain Modeling & Database Design](#3-domain-modeling--database-design)
4. [Concurrency & Race Conditions](#4-concurrency--race-conditions)
5. [Security: JWT & Authentication](#5-security-jwt--authentication)
6. [Authorization & Role-Based Access Control](#6-authorization--role-based-access-control)
7. [Spring Boot Internals](#7-spring-boot-internals)
8. [JPA, Hibernate & Transactions](#8-jpa-hibernate--transactions)
9. [REST API Design](#9-rest-api-design)
10. [Error Handling](#10-error-handling)
11. [Testing Strategy](#11-testing-strategy)
12. [Performance, Scaling & Production Readiness](#12-performance-scaling--production-readiness)
13. [Behavioral / Project-Story Questions](#13-behavioral--project-story-questions)

---

## 1. Project Overview & Motivation

### Q1.1 — Walk me through the project. What problem does QueueWise solve?

**Answer:**
QueueWise is a Spring Boot REST backend for **token-based queue management** in places like clinics, banks, salons, and government offices. Instead of customers physically standing in line, they:

1. Sign up / log in (JWT-based auth).
2. Pick a *service counter* (e.g., "Cash Counter 1" or "Dr. Smith — General").
3. Generate a digital token — they see their token number, the number of people ahead, and an estimated wait time (ETA).
4. Admins manage the queue from the other side — *call next*, *complete*, or *skip* tokens.

Every state transition is written to an append-only `queue_logs` table, which powers historical analytics (avg wait time per counter, etc.). The backend is stateless, secured with JWT + role-based access, and exposes a Swagger-documented REST API.

**Likely follow-ups:**
- *Why a backend-only project?* — It models a clean, layered REST architecture; the same API can plug into a web dashboard, mobile app, or kiosk.
- *Who are the users?* — Two roles: `USER` (customer) and `ADMIN` (staff who run the queue).

---

### Q1.2 — Why did you build this? What did you learn?

**Answer:**
The goal was to build something production-shaped — not a CRUD toy — covering patterns that recur across every real Spring Boot service:

- **Layered architecture** (controller → service → repository → entity).
- **Stateless JWT authentication** with role-based access at both URL and method level.
- **Concurrency safety** via pessimistic row-locking plus DB-level unique constraints as a belt-and-braces safety net.
- **State machines** with strict transition rules enforced in the service layer.
- **Append-only audit logging** as the source of truth for analytics.
- **Uniform error responses** via a single `@RestControllerAdvice`.

The trickiest learning was making *token issuance correct under contention* — see [§4](#4-concurrency--race-conditions).

---

## 2. Architecture & Design

### Q2.1 — Describe the architecture in detail.

**Answer:**
Classic **layered architecture** with one-way dependencies:

```
Client → JwtAuthenticationFilter → Spring Security → Controller → Service → Repository → Entity → PostgreSQL
```

Each layer has a single responsibility:

| Layer | Responsibility |
|-------|----------------|
| **Filter** (`JwtAuthenticationFilter`) | Extract JWT, verify signature & expiry, seed `SecurityContext`. |
| **Controller** | HTTP binding, validation (`@Valid`), delegate to service, wrap in `ResponseEntity`. |
| **Service** | Business rules, transactions, state machine enforcement. |
| **Repository** | Spring Data JPA interfaces; derived methods + custom JPQL/native queries. |
| **Entity** | `@Entity` classes mapped to Postgres tables. |

Cross-cutting modules:

- `security/` — JWT filter, `UserDetailsService`, current-user provider.
- `config/` — `SecurityConfig`, `OpenApiConfig`.
- `exception/` — custom exceptions + global `@RestControllerAdvice`.
- `util/JwtUtil` — token signing/parsing.
- `dto/` — request/response shapes (entities are never exposed directly).

**Likely follow-ups:**
- *Why not hexagonal/clean architecture?* — Overkill for a single-service app; layered architecture is well understood and Spring is opinionated around it. Hexagonal makes sense when you have many adapters (DB + queue + external APIs + CLI), which we don't.

---

### Q2.2 — Why DTOs? Why not return entities directly?

**Answer:**
Four reasons:

1. **API contract decoupling** — Hibernate-managed entities should not leak past the service boundary. Internal field renames must not break clients.
2. **Hiding sensitive fields** — `AuthResponse` returns user info but never the password hash. Entities have no `@JsonIgnore`.
3. **Validation surface** — `@NotBlank`, `@Email`, `@Pattern` belong on the *input* shape, not the persistence model.
4. **Derived/computed fields** — `TokenResponse.peopleAhead` and `estimatedWaitMinutes` are computed at read time. They have no place on a database row.

Returning entities also risks lazy-loading exceptions (`LazyInitializationException`) once the transaction closes mid-serialization.

---

### Q2.3 — How did you decide what belongs in the service vs. the controller?

**Answer:**
Controllers stay thin. They do exactly four things:

1. Bind the request (URL, headers, body).
2. Validate with `@Valid`.
3. Delegate to a service.
4. Wrap the result in `ResponseEntity` with the correct status code.

Anything more — business rules, state-machine transitions, transactional boundaries, multi-repository coordination — lives in the service.

The litmus test: "If I added a CLI or scheduler that needed this same logic, could it call into the service without going through HTTP?" If not, the logic is in the wrong place.

---

## 3. Domain Modeling & Database Design

### Q3.1 — Walk me through the data model.

**Answer:**
Four tables:

```
users (1) ──< tokens >── (1) service_counters
                  │
                  └─< queue_logs   (append-only audit)
```

- **`users`** — `id`, `name`, `email` (unique), `password` (BCrypt hash), `role` ENUM (`USER`/`ADMIN`), `created_at`. Renamed from `user` because that's a reserved keyword in Postgres.
- **`service_counters`** — `id`, `name` (unique), `description`, `token_prefix` (e.g., `"A"` → `"A007"`), `avg_service_time_minutes`, `active` (soft on/off), `next_token_sequence` (monotonically increasing — used for token-number generation, protected by pessimistic lock).
- **`tokens`** — `id`, `token_number`, `user_id` (FK), `service_counter_id` (FK), `status` (`WAITING`/`IN_PROGRESS`/`COMPLETED`/`SKIPPED`/`CANCELLED`), `created_at`, `called_at`, `finished_at`. Unique constraint on `(service_counter_id, token_number)`; indexes on `(service_counter_id, status)` and `(user_id)`.
- **`queue_logs`** — `id`, `token_id`, `counter_id`, `actor_id`, `event_type`, `from_status`, `to_status`, `event_time`. Append-only; no `@PreUpdate`.

---

### Q3.2 — Why store the enum as `STRING` instead of `ORDINAL`?

**Answer:**
`@Enumerated(EnumType.STRING)` writes `"USER"`/`"ADMIN"` into the column. `EnumType.ORDINAL` would write `0`/`1`.

**String is safer** because:
- If someone re-orders the enum constants (e.g., adds `MODERATOR` between `USER` and `ADMIN`), every existing ordinal row silently maps to a different role. That's catastrophic.
- Strings are human-readable when querying the database directly.
- The cost (a few extra bytes) is negligible.

The same reasoning applies to `TokenStatus`.

---

### Q3.3 — Why is the `queue_logs` table append-only?

**Answer:**
Three reasons:

1. **Audit & compliance** — once written, the record is the source of truth for "what actually happened". Mutating it would defeat the point.
2. **Simpler analytics** — historical wait times (`avg_wait_seconds_for_counter`) and event-stream reports rely on every transition being immutable.
3. **Concurrency** — append-only writes never lock existing rows. Readers and writers don't contend.

The entity deliberately has no `@PreUpdate` and no setter usage after the initial save.

---

### Q3.4 — Why do you have a `next_token_sequence` on the counter instead of `MAX(token_number) + 1`?

**Answer:**
Three reasons:

1. **Correctness under cancellation** — if user A gets `A007` and cancels, `MAX + 1` would still skip `A007`, which is correct, but if A007 was never saved (say a transaction rolled back), MAX would re-use the number. An explicit sequence cleanly separates "next number to assign" from "tokens currently in the system".
2. **Token numbering doesn't follow PK insertion order across counters** — sequence is *per counter*. A global PK doesn't help here.
3. **Concurrency control point** — by pinning the sequence to a single row on `service_counters`, we have an unambiguous row to lock with `PESSIMISTIC_WRITE`. Locking "the max of `tokens`" is awkward and broader than needed.

---

### Q3.5 — Why a unique constraint on `(service_counter_id, token_number)` if you already have a sequence?

**Answer:**
Defense in depth. The pessimistic lock makes duplicate numbers impossible *given correct application code*. The unique constraint defends against:

- Code regressions that accidentally remove the lock.
- Manual inserts (`INSERT INTO tokens ...` from psql).
- Bugs in custom batch jobs.
- Future refactors that move to optimistic locking incorrectly.

If application logic ever fails, the DB rejects the duplicate. Belt and braces.

---

### Q3.6 — Why `ddl-auto=update`? Would you use that in production?

**Answer:**
No. `update` is convenient in development because Hibernate auto-creates missing tables and columns. In production it's dangerous because:
- It can't drop columns or change types safely.
- There's no migration history.
- It can lock large tables silently.

For production I'd switch to `ddl-auto=validate` and manage migrations with **Flyway** or **Liquibase** — versioned SQL migrations checked into git, applied at startup, with explicit rollback procedures.

---

## 4. Concurrency & Race Conditions

### Q4.1 — Walk me through token issuance under concurrent requests. What can go wrong?

**Answer:**
Without a lock, two concurrent `POST /api/tokens` requests at the same counter could:
1. Both read `next_token_sequence = 7`.
2. Both compute token number `"A007"`.
3. Both call `save()`.
4. One commit wins; the other crashes with a `ConstraintViolationException` from the unique constraint — leaking a 500 to a client who did nothing wrong.

To prevent this:

```java
ServiceCounter counter = entityManager.find(
    ServiceCounter.class,
    counterId,
    LockModeType.PESSIMISTIC_WRITE);
```

This emits a `SELECT … FOR UPDATE` on the `service_counters` row, serializing all token issuance for that counter. Other counters remain fully parallel.

Sequence:
```
Tx A:  SELECT … FOR UPDATE (counter 1) → seq=7  → INSERT A007 → COMMIT (lock released)
Tx B:                                                                ↳ acquires lock → seq=8 → INSERT A008 → COMMIT
```

**Likely follow-ups:**

- *Why not optimistic locking with `@Version`?* — Optimistic fails late: Tx B would attempt to commit, get a `StaleObjectStateException`, and we'd have to retry. Under high contention this thrashes. Pessimistic is appropriate when conflict is *likely* (the same counter, same moment), which is exactly the case here.
- *What's the downside of pessimistic locks?* — They serialize, so throughput per counter is bounded. But token issuance per counter has a natural ceiling (a human counter can't serve thousands/sec), so it's fine.

---

### Q4.2 — Why pessimistic locking over optimistic locking here?

**Answer:**

| | Pessimistic | Optimistic |
|---|-------------|-----------|
| **Best for** | High contention (likely conflict) | Low contention (rare conflict) |
| **Cost** | Holds row lock for the txn's duration | Retry on conflict |
| **Failure mode** | Threads wait | Threads abort + retry |

Token issuance is a textbook high-contention scenario: multiple users *will* tap "get token" at the same counter at the same moment. Optimistic would cause repeated rollback-and-retry. Pessimistic just queues them — faster overall, simpler code.

For low-conflict updates (e.g., updating counter name), I'd use no locking — Hibernate dirty-checking is enough.

---

### Q4.3 — What if you scaled to multiple app servers? Does pessimistic locking still work?

**Answer:**
Yes — the lock is at the **database row level**, not the JVM level. `SELECT … FOR UPDATE` is enforced by Postgres regardless of how many app instances run. That's the main reason to push concurrency control down to the DB rather than implementing it in the app (e.g., with `synchronized` blocks, which only work in one JVM).

---

### Q4.4 — Could a deadlock happen here?

**Answer:**
Not in token issuance, because each transaction locks **a single row** (one counter) and holds it briefly. Deadlocks require a cycle (Tx A holds row 1 wanting row 2; Tx B holds row 2 wanting row 1).

If we later added a transfer-token-between-counters feature, we'd need to lock rows in a consistent order (e.g., always `min(id), max(id)`) to avoid deadlocks.

---

### Q4.5 — What does `@Transactional(readOnly = true)` actually do?

**Answer:**
Two things:

1. **Hibernate skips dirty-checking** at flush time — the persistence context isn't compared against the DB for changes. For read-heavy operations (e.g., `AnalyticsService`), that's a meaningful CPU win.
2. **The connection may be marked read-only** at the JDBC driver level, allowing some drivers to route to a read replica.

It does **not**, by itself, prevent writes — but flushing won't happen, so accidental writes get lost.

---

## 5. Security: JWT & Authentication

### Q5.1 — Walk me through the JWT auth flow end-to-end.

**Answer:**

**Signup / Login:**
1. Client posts `email + password`.
2. `AuthService` calls `AuthenticationManager.authenticate(...)`, which uses `CustomUserDetailsService` to load the user by email and `BCryptPasswordEncoder` to compare the supplied password against the stored hash.
3. On success, `JwtUtil.generateToken(email, role)` builds a JWT with `sub=email`, `role` claim, `iat=now`, `exp=now+24h`, signed with HMAC-SHA256.
4. JWT returned in `AuthResponse`.

**Every subsequent request:**
1. Client sends `Authorization: Bearer <jwt>`.
2. `JwtAuthenticationFilter` (an `OncePerRequestFilter`) extracts the token.
3. `jwtUtil.extractEmail(jwt)` parses + verifies the signature.
4. `CustomUserDetailsService.loadUserByUsername(email)` loads the user.
5. `jwtUtil.isTokenValid(jwt, email)` checks email matches + token is not expired.
6. `UsernamePasswordAuthenticationToken` is placed into `SecurityContextHolder` with the user's authorities (`ROLE_USER` / `ROLE_ADMIN`).
7. The rest of the filter chain treats the request as authenticated.

The filter is registered **before** `UsernamePasswordAuthenticationFilter` so role-based rules see the populated `SecurityContext`.

---

### Q5.2 — Why JWT? Why not sessions?

**Answer:**
JWT is **stateless** — the server doesn't store session state, so:
- **Horizontal scaling** is trivial. Any instance can validate any token; no sticky sessions or shared session store needed.
- **No CSRF concerns** for SPA/mobile clients sending tokens via `Authorization` header (cookies are the main CSRF vector).

Trade-offs:
- **Revocation is harder** — a session can be killed instantly; a JWT lives until it expires. We'd need a blacklist or short expiries + refresh tokens to handle revocation.
- **Token size** — JWTs are larger than session IDs, sent on every request.

For an API-first backend with mobile/SPA clients, JWT is the natural choice. For a server-rendered web app on a single instance, sessions might be simpler.

---

### Q5.3 — Why HS256 (HMAC) and not RS256 (RSA)?

**Answer:**
HS256 uses a **shared secret** — fast, simple, fewer moving parts. Appropriate when **the same service issues and validates** the JWT (our case).

RS256 uses a **public/private key pair** — the issuer signs with the private key; anyone with the public key can verify. Appropriate when JWTs are issued by one service and verified by many (e.g., an external IdP, federated services).

For a single backend, HS256 is correct. If we later split auth into its own microservice or used an external OAuth/OIDC provider, RS256 (or ES256) would become the right choice.

---

### Q5.4 — Where does the JWT secret come from? What are the production concerns?

**Answer:**
It's read via `@Value("${app.jwt.secret}")` in `JwtUtil`. In `application.properties` it has a placeholder for dev. In production:

- The secret must be **at least 32 bytes** (HMAC-SHA256 requires it).
- Must be stored as an **environment variable** or in a **secrets manager** (AWS Secrets Manager, HashiCorp Vault, GCP Secret Manager) — not committed to git.
- Should be **rotated periodically**. Rotation requires a transition window — either run two secrets in parallel (verify with both, sign with new) or accept that all live JWTs become invalid at rotation.

If the secret leaks, anyone can mint JWTs for any user — game over. So secret hygiene is critical.

---

### Q5.5 — Why BCrypt and not SHA-256 / Argon2 / plain hash?

**Answer:**

- **Plain hash (SHA-256, MD5)** is broken — fast hashes are trivially brute-forced with GPUs and rainbow tables.
- **BCrypt** is a deliberately slow, adaptive hash with a per-password salt baked in. Slowness is a feature: attackers can't try billions of hashes per second.
- **Argon2** is the modern preferred choice (won the Password Hashing Competition). Memory-hard, so even more resistant to GPU/ASIC brute force. If starting fresh today and Spring's support is mature, Argon2 is better. BCrypt is still industry-standard and safe.

`BCryptPasswordEncoder` defaults to 10 work-factor rounds (~100ms per hash on modern hardware). Adjustable upward as hardware gets faster.

---

### Q5.6 — How would you implement logout / token revocation with JWT?

**Answer:**
JWT is stateless by design — there's no "session" to kill. Options:

1. **Short expiry + refresh tokens** — access tokens live 5–15 minutes, refresh tokens (stored server-side or in HttpOnly cookie) used to mint new access tokens. Revoke = drop the refresh token.
2. **Server-side blacklist** — on logout, store the JWT's `jti` (token id) in Redis with a TTL equal to its remaining lifetime. The filter checks the blacklist on every request. Defeats statelessness somewhat but simple.
3. **Token version / "logout everywhere"** — store a `tokenVersion` integer per user. Embed it in the JWT. On password change or logout-all, increment the version — old tokens fail validation.

The README's roadmap calls out "Refresh-token rotation" — that's the path I'd take.

---

### Q5.7 — Is the JWT susceptible to XSS or CSRF?

**Answer:**

- **CSRF** — only an issue if the token is stored in a cookie that the browser sends automatically. Since clients send the JWT in the `Authorization` header (and CSRF is disabled in `SecurityConfig` because we're stateless), CSRF isn't applicable.
- **XSS** — *much* bigger risk. If a client stores the JWT in `localStorage` and the page has an XSS vulnerability, the attacker reads the JWT and impersonates the user. Mitigations:
  - Strong CSP headers.
  - Store JWT in an `HttpOnly`, `Secure`, `SameSite=Strict` cookie (but then you do need CSRF protection).
  - Short expiries.

The backend can't fully mitigate XSS — that's a frontend concern. But we can ship secure defaults (CSP headers, short expiries, secure transport).

---

## 6. Authorization & Role-Based Access Control

### Q6.1 — How is role-based access control enforced?

**Answer:**
Two layers:

1. **URL-level** in `SecurityConfig`:
   ```java
   .requestMatchers("/auth/**", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
   .anyRequest().authenticated()
   ```
2. **Method-level** with `@PreAuthorize("hasRole('ADMIN')")` on controllers, enabled by `@EnableMethodSecurity`.

The two-layer approach gives:
- Broad public/auth boundaries at the URL level.
- Fine-grained role rules at the method level (and even per-method on the same controller if needed).

`hasRole('ADMIN')` checks for the authority `"ROLE_ADMIN"` — the `ROLE_` prefix is implicit. `CustomUserDetailsService` already prepends it.

---

### Q6.2 — How do you handle resource ownership (e.g., a user can only cancel their own token)?

**Answer:**
`@PreAuthorize` is great for role checks but awkward for ownership checks. So in `TokenService.cancel(tokenId)`:

```java
if (!token.getUser().getId().equals(currentUser.getId())
    && !currentUser.getRole().equals(Role.ADMIN)) {
    throw new AccessDeniedException(...);
}
```

That is, the controller's `@PreAuthorize` only checks "authenticated", and the **service** enforces ownership (and the admin escape hatch) explicitly. The `GlobalExceptionHandler` maps `AccessDeniedException` to 403.

This keeps domain logic in the service layer where it belongs, instead of cramming SpEL into a `@PreAuthorize` like:
```java
@PreAuthorize("hasRole('ADMIN') or @tokenService.isOwner(#id, authentication.name)")
```

which works but is harder to read and test.

---

### Q6.3 — How does the system prevent a regular user from promoting themselves to admin?

**Answer:**

- The signup DTO (`SignupRequest`) **does not include a `role` field**. New users always get `Role.USER` set server-side in `AuthService.signup`.
- The only path to admin is `PATCH /users/{id}/promote`, which requires `@PreAuthorize("hasRole('ADMIN')")`. A non-admin calling it gets 403.

The chicken-and-egg problem (no admins exist initially) is solved by manually running `UPDATE users SET role = 'ADMIN' WHERE email = ...` in SQL once at bootstrap. After that, the first admin promotes others through the API.

---

## 7. Spring Boot Internals

### Q7.1 — What does `@SpringBootApplication` actually do?

**Answer:**
It's a meta-annotation composing three things:

1. **`@Configuration`** — marks the class as a source of `@Bean` definitions.
2. **`@EnableAutoConfiguration`** — Spring Boot inspects the classpath and the existing beans, then auto-configures everything it can: embedded Tomcat (because `spring-boot-starter-web` is on the classpath), a `DataSource` (because Postgres driver is on the classpath), JPA, Security filter chain, etc.
3. **`@ComponentScan`** — scans the package of the annotated class and all sub-packages, registering classes annotated with `@Component`, `@Service`, `@Repository`, `@Controller`/`@RestController`.

`SpringApplication.run(...)` boots embedded Tomcat, reads `application.properties` / env vars, creates the bean container, wires everything together, and blocks until the JVM exits.

---

### Q7.2 — How does Spring know which beans to inject? What if there are multiple candidates?

**Answer:**
Spring scans the classpath, finds annotated classes (`@Component`, `@Service`, etc.) plus `@Bean` methods, and builds a graph by **type**. When a constructor parameter has type `UserRepository`, Spring finds the one bean of that type and injects it.

If there are multiple candidates, Spring throws `NoUniqueBeanDefinitionException`. Resolve with:
- `@Primary` — pick a default.
- `@Qualifier("name")` — pick by bean name.
- Inject by collection — `List<MyInterface>` to inject all implementations.

In this project there's only one candidate per type (one `UserRepository`, one `PasswordEncoder`, etc.), so ambiguity never arises.

---

### Q7.3 — What's the difference between `@Component`, `@Service`, `@Repository`, and `@Controller`?

**Answer:**
Functionally identical — they all make Spring create a singleton bean. They differ in **intent and one extra behavior**:

- `@Component` — generic.
- `@Service` — marks a service-layer bean (purely semantic).
- `@Repository` — semantic, **plus** enables JPA exception translation (Hibernate's `PersistenceException` becomes Spring's `DataAccessException`).
- `@Controller` — semantic, used by Spring MVC's request dispatcher.
- `@RestController` = `@Controller` + `@ResponseBody` — every method's return value is automatically serialized to JSON.

Using the semantically correct annotation makes intent obvious and unlocks the small behaviors specific to that role.

---

### Q7.4 — How does dependency injection work in this project? Why constructor injection?

**Answer:**
Every Spring bean uses **constructor injection**, made concise via Lombok's `@RequiredArgsConstructor`, which generates a constructor for every `final` field.

Why constructor over field injection (`@Autowired` on a field):

1. **Immutability** — `final` fields can't be reassigned. Safer in multi-threaded code.
2. **Required dependencies are obvious** — you can't construct the bean without them.
3. **Easier testing** — no Spring context needed; just `new MyService(mockRepo, mockEncoder)`.
4. **Cyclic dependencies fail fast** at startup, not at runtime.

Field injection is convenient but discouraged for the reasons above.

---

### Q7.5 — What is the bean lifecycle?

**Answer:**
For each bean:

1. **Instantiation** — Spring calls the constructor (injecting dependencies).
2. **Properties / setters** populated (rarely used with constructor injection).
3. **`@PostConstruct`** — initialization hook called after dependencies are wired.
4. Bean is ready for use; lives as a **singleton** for the container's lifetime.
5. **`@PreDestroy`** called on container shutdown.

Most beans in this project don't need lifecycle hooks; they're stateless and rely on Spring to wire them.

---

## 8. JPA, Hibernate & Transactions

### Q8.1 — Explain `@Transactional`. When does it commit / roll back?

**Answer:**
Spring wraps the annotated method in a **proxy** that:

1. Opens a transaction (`BEGIN`) before the method runs.
2. Lets the method execute.
3. On normal return → `COMMIT`.
4. On unchecked exception (`RuntimeException`) → `ROLLBACK`.
5. On checked exception → by default **commits**. Override with `@Transactional(rollbackFor = MyException.class)`.

Important gotchas:

- **Self-invocation doesn't work** — calling `this.someTransactionalMethod()` from another method in the same class bypasses the proxy. You need to call through Spring (`@Autowired` self, or refactor).
- **Propagation** — default is `REQUIRED` (joins an existing transaction or starts a new one). `REQUIRES_NEW` starts a new transaction even if one is in progress. Useful for "always log this even if the outer txn rolls back".

In this project, `AuthService.signup`, `TokenService.generate`, `QueueService.callNext/complete/skip` are transactional. `AnalyticsService` is `@Transactional(readOnly = true)`.

---

### Q8.2 — What is the N+1 problem? How would it bite this project?

**Answer:**
If `Token.user` and `Token.serviceCounter` are eagerly fetched (or accessed in a loop), listing N tokens triggers 1 query for the tokens + N queries for the joined entities = N+1.

Mitigations:
1. **`fetch = LAZY`** (the default for `@ManyToOne` in this project's entities) — defers the join until accessed.
2. **JPQL `JOIN FETCH`** for the specific cases where you do need the joined data:
   ```java
   @Query("SELECT t FROM Token t JOIN FETCH t.serviceCounter WHERE t.user.id = :userId")
   List<Token> findMyTokensWithCounter(@Param("userId") Long userId);
   ```
3. **Entity Graphs** — declarative alternative to `JOIN FETCH`.
4. **DTO projections** — `SELECT new com.queuewise.app.dto.TokenSummary(t.id, t.tokenNumber, sc.name) FROM Token t JOIN t.serviceCounter sc` — single query, only the needed columns.

In QueueWise, `TokenResponse` is built inside a transaction so lazy fetches still work; for high-volume endpoints I'd switch to projections.

---

### Q8.3 — What's the persistence context? Does it cause problems?

**Answer:**
The **persistence context** (a.k.a. first-level cache) is a per-transaction in-memory map of `id → managed entity`. Within one transaction:
- `find()` checks the context before hitting the DB.
- Loading the same entity twice returns the same Java object.
- Changes to managed entities are **dirty-checked** and flushed at commit.

Problems:
- **Long transactions** keep entities in memory — can blow heap if you load thousands.
- **Stale reads** — if the DB changes outside the txn, the context doesn't notice.

Mitigations in this project:
- Transactions are scoped to a single service method (short-lived).
- Read-only methods use `@Transactional(readOnly = true)` so dirty-checking is skipped.

---

### Q8.4 — Why are the `@ManyToOne` relationships LAZY?

**Answer:**
By spec, `@ManyToOne` defaults to **EAGER**. We override to `LAZY`:

```java
@ManyToOne(fetch = FetchType.LAZY)
@JoinColumn(name = "user_id")
private User user;
```

EAGER loads `User` and `ServiceCounter` on every `Token` fetch — wasted work when listing 100 tokens just for a status report. LAZY defers until first access.

Trade-off: code must access lazy fields **inside the transaction**, or you'll see `LazyInitializationException` once the session closes. The service converts to DTO inside the transaction, so we're safe.

---

### Q8.5 — How do derived query methods work? When do you need `@Query`?

**Answer:**
Spring Data parses the **method name** to generate JPQL:

- `findByEmail(String email)` → `SELECT u FROM User u WHERE u.email = :email`.
- `findByUserIdOrderByCreatedAtDesc(Long userId)` → ordering included.
- `existsByName(String name)` → `SELECT count(...) > 0`.
- `countByServiceCounterIdAndStatus(...)` → `COUNT(*)` with two predicates.

When method-name parsing isn't enough — joins, aggregates, complex predicates, native SQL — switch to `@Query`:

```java
@Query("SELECT COUNT(t) FROM Token t " +
       "WHERE t.serviceCounter.id = :counterId " +
       "  AND t.status = 'WAITING' " +
       "  AND t.createdAt < :myCreatedAt")
long countPeopleAhead(@Param("counterId") Long counterId, @Param("myCreatedAt") Instant myCreatedAt);
```

And for things that **can't be expressed in JPQL** (e.g., Postgres-specific `EXTRACT(EPOCH FROM ...)` for avg wait time), use `@Query(nativeQuery = true)`.

---

## 9. REST API Design

### Q9.1 — How did you choose HTTP verbs and URL structures?

**Answer:**
RESTful conventions:

| Verb | Use |
|------|-----|
| `GET` | Read; idempotent, no side effects. |
| `POST` | Create or non-idempotent action (`/queue/{id}/next`). |
| `PUT` | Full replacement of a resource. |
| `PATCH` | Partial update (e.g., `/tokens/{id}/cancel`, `/services/{id}/activate`). |
| `DELETE` | Remove a resource. |

URLs use plural nouns for collections (`/tokens`, `/services`, `/users`). Actions that don't map cleanly to CRUD are exposed as sub-resources (`/queue/{counterId}/next`).

`PATCH` is used for cancel/activate/deactivate because they change state on an existing resource without replacing it fully.

---

### Q9.2 — Why do some endpoints use `POST` for actions instead of `PATCH`?

**Answer:**
`/queue/{counterId}/next` is a `POST` because it's not modifying *one* resource — it picks the next waiting token and transitions it. From the client's POV it's an action ("call next"), not a partial update of a specific token whose ID they know upfront.

A pure REST purist might model it as `PATCH /tokens/{id}` with body `{ "status": "IN_PROGRESS" }`, but that pushes state-machine logic into the client. The "action endpoint" pattern keeps the API expressive of intent.

---

### Q9.3 — How are validation errors returned?

**Answer:**
`@Valid` on a `@RequestBody` triggers Bean Validation. Failures throw `MethodArgumentNotValidException`, which `GlobalExceptionHandler` maps to:

```json
{
  "timestamp": "2026-06-07T12:34:56.789Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/auth/signup",
  "details": ["email: must be a valid email address", "password: size must be between 6 and 100"]
}
```

The `details` array contains one entry per failed field, in `field: message` format. Clients can map these to per-field error UI.

---

### Q9.4 — How is the API documented?

**Answer:**
**springdoc-openapi** generates Swagger UI from the controllers + DTOs at runtime:
- `/api/v3/api-docs` — OpenAPI 3 JSON spec.
- `/api/swagger-ui.html` — interactive UI.

`OpenApiConfig` adds the `bearerAuth` security scheme so the "Authorize" button in the UI lets you paste a JWT, and every subsequent request from the UI includes `Authorization: Bearer <token>`.

The generated docs are always in sync with the code (no separate doc to drift), which is the main win over hand-written docs.

---

## 10. Error Handling

### Q10.1 — Walk me through the exception-handling strategy.

**Answer:**
Three building blocks:

1. **Custom exceptions** — `ResourceNotFoundException`, `BadRequestException`. Both extend `RuntimeException` so they don't need to be declared in `throws`.
2. **Uniform error DTO** — `ApiError` with `timestamp`, `status`, `error`, `message`, `path`, `details`.
3. **`GlobalExceptionHandler`** — a `@RestControllerAdvice` mapping each exception to an `ApiError` + HTTP status:

| Exception | Status |
|-----------|--------|
| `ResourceNotFoundException` | 404 |
| `BadRequestException` | 400 |
| `MethodArgumentNotValidException` | 400 (with per-field details) |
| `BadCredentialsException` / `UsernameNotFoundException` | 401 |
| `AccessDeniedException` | 403 |
| Any other `Exception` | 500 (generic message — no stack trace leaks) |

Result: every error endpoint returns the same JSON shape, controllers don't need try/catch, and stack traces never leak to clients.

---

### Q10.2 — Why never expose stack traces?

**Answer:**
Two reasons:

1. **Security** — stack traces reveal implementation details (class names, package structure, library versions, sometimes SQL fragments). An attacker uses these to fingerprint the stack and find exploits.
2. **UX** — they're noise for legitimate clients.

`GlobalExceptionHandler` catches every `Exception` not explicitly mapped and returns a generic 500 with message "Unexpected server error". The actual exception is logged with full stack trace **on the server** for operators.

---

## 11. Testing Strategy

### Q11.1 — How would you test this codebase?

**Answer:**
Three layers, matching the layered architecture:

1. **Unit tests** (`JUnit 5` + `Mockito`):
   - Services with mocked repositories. Fast, focused on business logic, state-machine transitions, ownership checks.
   - Verify exceptions thrown for invalid input.
2. **Slice tests**:
   - `@WebMvcTest` — controller layer with `MockMvc`. Verifies routing, validation, status codes, JSON shapes. Spring Security can be mocked with `@WithMockUser`.
   - `@DataJpaTest` — repository layer against an in-memory or Testcontainers Postgres. Verifies derived queries and custom JPQL/native SQL.
3. **Integration tests** (`@SpringBootTest` + Testcontainers Postgres):
   - End-to-end flows: signup → login → issue token → cancel.
   - Verify HTTP status codes, JSON responses, DB state, and authorization rules.

I'd target the trickiest paths first:
- Token issuance under concurrency (use parallel threads to hit `POST /tokens` and verify no duplicates).
- State-machine transition violations (e.g., complete a `WAITING` token → expect 400).
- Authorization (non-owner cancels someone else's token → 403).
- JWT validation (expired token → 401; tampered token → 401).

---

### Q11.2 — How would you test the concurrency safety of token issuance?

**Answer:**
A focused integration test:

```java
@Test
void concurrent_token_issuance_at_same_counter_produces_unique_numbers() throws Exception {
    int threads = 50;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch ready = new CountDownLatch(threads);
    CountDownLatch start = new CountDownLatch(1);

    List<Future<String>> futures = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
        futures.add(pool.submit(() -> {
            ready.countDown();
            start.await();
            return tokenService.generate(userId, counterId).getTokenNumber();
        }));
    }

    ready.await();
    start.countDown();   // release all threads simultaneously

    Set<String> tokenNumbers = futures.stream().map(this::unwrap).collect(toSet());
    assertEquals(threads, tokenNumbers.size());   // all unique
}
```

Use Testcontainers for a real Postgres (in-memory H2 doesn't fully model `SELECT … FOR UPDATE`).

---

## 12. Performance, Scaling & Production Readiness

### Q12.1 — What would you change to make this production-ready?

**Answer:**
The README's roadmap lists the main gaps:

1. **Flyway migrations** instead of `ddl-auto=update`.
2. **Rate limiting** on `/auth/**` to slow brute force (Bucket4j + Redis, or a gateway like NGINX/Cloudflare).
3. **Refresh-token rotation** + short access-token lifetimes.
4. **Secrets in a vault**, not env vars committed to dotenv files.
5. **WebSocket / SSE** for live queue updates instead of polling.
6. **Notifications** (email / SMS / push) when "you are next".
7. **Multi-tenant support** — currently a single org's data; production needs an `organization_id` column on every table and tenancy enforcement at the service layer.
8. **Observability** — structured JSON logging, Prometheus metrics (request latency, queue length per counter), distributed tracing (OpenTelemetry).
9. **CI/CD** — GitHub Actions running `mvn verify` + coverage on every PR; Docker images pushed on merge to main.
10. **Container deployment** — Dockerfile + Compose for local; Kubernetes manifests or Helm chart for prod.
11. **DB connection pool tuning** — HikariCP defaults are reasonable; tune `maximumPoolSize` based on load tests.
12. **Pagination** on list endpoints (`/services/all`, `/queue/{id}`) — currently they return everything.

---

### Q12.2 — How would you scale this horizontally?

**Answer:**
The app is already stateless (JWT, no sessions), so:

1. Put N app instances behind a load balancer. No sticky sessions needed.
2. Single Postgres primary handles all writes; add **read replicas** for analytics queries (route `@Transactional(readOnly = true)` traffic).
3. The **per-counter pessimistic lock** serializes token issuance at one counter — but across counters, throughput scales linearly.
4. Add **Redis** for rate limiting and a JWT blacklist (if implementing logout).
5. **CDN** for any static assets (Swagger UI, if served).

Bottleneck order under load: usually it's the DB write path (Postgres primary), then auth (BCrypt is intentionally slow), then network. Profiling under realistic load is essential before guessing.

---

### Q12.3 — How would you handle 10,000 concurrent users?

**Answer:**

- **Throughput math first.** Token issuance per counter is bounded by lock contention — maybe 50-100 tokens/sec per counter is a comfortable ceiling. With 100 counters that's 5k-10k tokens/sec, well within a tuned Postgres primary.
- **Caching for reads.** Counter list, ETA snapshots — cache in Redis with short TTL.
- **Background analytics.** Move dashboard aggregations to a materialized view, refreshed every N seconds, rather than computing on every request.
- **WebSockets** for live updates — polling `/tokens/{id}` from 10k clients would crush the DB. Push updates instead.
- **Async non-critical work.** Audit-log writes could be offloaded to Kafka if they become a bottleneck (they wouldn't at this scale).
- **Load test before assuming.** Use k6 or Gatling to model real traffic and find actual bottlenecks.

---

### Q12.4 — What if a user spams the signup endpoint?

**Answer:**
Currently nothing stops them. Mitigations:

1. **Rate limiting** at the gateway or in-app (Bucket4j + Redis) — e.g., 10 signups per IP per hour.
2. **CAPTCHA** (reCAPTCHA / hCaptcha) on the frontend.
3. **Email verification** — signup creates an unverified user; they can't log in until they click an email link. Discourages disposable-email abuse.
4. **Account creation logging** — flag IPs creating many accounts.

I'd start with rate limiting + email verification — biggest bang for buck.

---

## 13. Behavioral / Project-Story Questions

### Q13.1 — What was the trickiest part of building this?

**Answer:**
Getting **token issuance correct under concurrency**. The naive code looks fine in isolation — read the sequence, format the number, save the token — but two simultaneous requests would either crash on the unique constraint or, in a worse universe without the constraint, silently issue duplicate numbers.

Walking through the failure scenarios is what motivated:
- Pessimistic locking on the counter row.
- The unique constraint as a DB-level safety net.
- The state machine in the service layer (rather than trusting clients to send valid status updates).

The lesson generalized: **don't trust the application layer alone**. Push invariants into the database where possible.

---

### Q13.2 — What would you do differently if you started over?

**Answer:**

1. **Flyway from day one.** `ddl-auto=update` is convenient but creates technical debt you'll have to migrate out of later.
2. **Smaller transactions.** Some service methods read more data than they strictly need before mutating — fine at small scale, but I'd be more deliberate about where the txn boundary sits.
3. **Pagination everywhere.** `findAll` returns everything. At scale that's a memory bomb. Page-based responses with `?page=0&size=20` are easier to add upfront than retrofit.
4. **Better audit context.** The `queue_logs.actor_id` can be null for "system" events, but I never built a system actor convention. I'd add a `system_actor` constant or distinguish via `event_type`.
5. **Idempotency keys.** `POST /tokens` doesn't have an idempotency key — a flaky network could cause double-issuance from the client's retry. An `Idempotency-Key` header pattern would prevent that.

---

### Q13.3 — What trade-offs did you deliberately make?

**Answer:**

- **JWT over sessions** — gave up easy server-side revocation for statelessness + horizontal scaling.
- **Pessimistic locking** — gave up some throughput per counter to get correctness without retry loops.
- **`ddl-auto=update`** — accepted dev-time convenience knowing prod would need Flyway.
- **No real-time push** — accepted polling-based clients for now; WebSockets is on the roadmap.
- **Single-tenant** — kept the data model simple. Multi-tenancy is a from-scratch redesign (every query gets an `org_id` predicate, RLS in Postgres, etc.) — deferred deliberately.
- **DTOs hand-written** — no MapStruct or similar. Adds ceremony but every conversion is explicit and easy to read.

---

### Q13.4 — If asked to add a feature like "notify users when they're next", how would you approach it?

**Answer:**

1. **Clarify requirements.** Push notification? Email? SMS? All three? What's "next" — top of the queue, or one behind the current `IN_PROGRESS`?
2. **Design.**
   - Add a `notification_preferences` table or columns on `users` (email, phone, push token).
   - Hook into `QueueService.callNext` — when token A is called, look up the next `WAITING` token (B) and dispatch a notification.
   - Notification dispatch should be **async** (Spring `@Async` or, better, push to Kafka / a job queue) so the call-next API stays fast and doesn't fail if SMTP/SMS is down.
3. **Failure handling.** Retries with exponential backoff; dead-letter queue for permanent failures.
4. **Testing.** Mock the notification dispatcher; verify it's called with the right token. Integration test the queue flow end-to-end with a stub dispatcher.
5. **Roll out behind a feature flag** so we can turn it off if it misbehaves in prod.

---

### Q13.5 — Tell me about a bug you found and fixed.

**Answer:**
*(Tailor to actual experience — example template:)*

While building token issuance, I initially used `repository.save()` *inside* a method that wasn't `@Transactional`. Hibernate would flush at unpredictable times — depending on whether a downstream query forced a flush — leading to occasional `ConstraintViolationException`s in tests that ran in a different order locally vs. CI.

Root cause: the `nextTokenSequence` increment was happening on a managed entity but not getting flushed before the `INSERT` into `tokens`, so two concurrent operations could read the same sequence value.

Fix: added `@Transactional` to the method and switched to `entityManager.find(..., LockModeType.PESSIMISTIC_WRITE)` to make the lock + read + write a single atomic operation.

Lesson: **Hibernate's lazy flush + cascading saves can produce non-deterministic ordering**. Explicit transactions and locks make the ordering visible and testable.

---

## Closing Notes for the Candidate

When answering, ground every claim in code: cite the file, the annotation, the method name. Interviewers will trust answers that quote specifics ("`TokenService.generate` uses `LockModeType.PESSIMISTIC_WRITE` on the `ServiceCounter` row") more than abstract ones ("we use locking").

If you don't know the answer to a deep follow-up, say so — and explain how you'd find out. That beats guessing.

Good luck.

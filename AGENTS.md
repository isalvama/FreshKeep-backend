# AGENTS.md

Spring Boot 4.0.7 / Spring AI 2.0.0 (Java 21) backend. Modular monolith — each feature module is internally hexagonal (ports & adapters). Build with the Maven wrapper `./mvnw`, not a system `mvn`. No CI is configured; `./mvnw test` locally is the only gate.

`README.md` is the authoritative deep-dive (architecture, exception tree, AI adapters, query ports) — read it before major work. `CLAUDE.md` is **stale** (predates `product`, `shopping_receipt` and `admin` being implemented); trust the README and code over it.

## Commands

```bash
./mvnw test                          # all tests (needs Docker: Testcontainers Postgres)
./mvnw test -Dtest=ClassName         # single test class
./mvnw test -Dtest=ClassName#method  # single test method
./mvnw clean compile                  # compile — no lint/format tooling is configured
./mvnw clean package                  # build jar (target/fresh-keep-*.jar; Dockerfile does this with -DskipTests)
./mvnw spring-boot:run                # run locally (needs env vars below + a profile, dev|prod)
```

No checkstyle/spotless/error-prone is configured; `./mvnw clean compile` is the typecheck. Lombok runs as an annotation processor via `annotationProcessorPaths` in pom.xml — don't remove that when editing the build.

**Spring Boot 4 toolchain gotchas** (old Spring Boot 3 / Jackson 2 / Testcontainers 1 imports will not compile):
- Jackson is **3.x**: use `tools.jackson.databind.ObjectMapper` (main code does). Annotations are still `com.fasterxml.jackson.annotation.*` (e.g. `@JsonFormat`).
- Testcontainers is **2.x**: `org.testcontainers.postgresql.PostgreSQLContainer` (not `org.testcontainers.containers.*`); artifacts `testcontainers-postgresql` / `testcontainers-junit-jupiter`.
- SB4 test package moves: `@AutoConfigureMockMvc`/`@WebMvcTest` are under `org.springframework.boot.webmvc.test.autoconfigure`; use `org.springframework.test.context.bean.override.mockito.MockitoBean` (not the old `org.springframework.boot.test.mock.mockito`) and `...MockitoSpyBean`.

## Running the app

Via Docker Compose (Postgres + app), not bare `java -jar`:

```bash
docker compose -f docker-compose.dev.yml up
docker compose -f docker-compose.prod.yml up
```

Secrets live in `.env` (gitignored). Required and optional env vars are documented in README §Environment variables: `GOOGLE_GENAI_API_KEY` (Gemini), `CLOUDINARY_CLOUD_NAME/API_KEY/API_SECRET`, `JWT_SECRET`, `JWT_EXPIRATION`, plus compose-specific `DEV_POSTGRES_*` / `PROD_POSTGRES_*` and port vars. Optional: `ADMIN_BOOTSTRAP_EMAIL/PASSWORD` (first admin) and `CORS_ALLOWED_ORIGINS`. There is no `.env.example` yet.

- The GenAI env var is `GOOGLE_GENAI_API_KEY`; compose maps it to `SPRING_AI_GOOGLE_GENAI_API_KEY` for Spring's relaxed binding. Either spelling resolves to `spring.ai.google.genai.api-key`.
- Both compose stacks expect a local Ollama daemon on `localhost:11434` (via `host.docker.internal`, set through `SPRING_AI_OLLAMA_BASE_URL`) with `llama3.1:latest` pulled — receipt processing/review and product-move expiration recalculation fail without it.
- Both profiles set `spring.jpa.hibernate.ddl-auto=validate`; schema changes go through a new Flyway migration in `src/main/resources/db/migration` (`V{n}__description.sql`), never Hibernate auto-DDL.

## Tests

- **All integration/adapter tests need Docker** — Testcontainers spins up real Postgres, including the many `@DataJpaTest` persistence tests; almost every class declares its own `postgres:16-alpine` container, while `TestcontainersConfiguration` (used by `TestFreshKeepApplication`) uses `postgres:latest`. No H2/test doubles for persistence (the `h2` dependency is not used by tests).
- **Integration tests do not validate migrations**: the HTTP integration tests (via the shared `AbstractFreshKeepIntegrationTest` base) override `spring.jpa.hibernate.ddl-auto=update` via `@TestPropertySource`, so a missing Flyway migration can still pass there. Add the `src/main/resources/db/migration/V{n}__*.sql` file explicitly — dev/prod run with `validate`.
- **HTTP endpoint coverage is split per API area** — one top-level test class per area (`AccountIntegrationTest`, `CorsIntegrationTest`, `AdminIntegrationTest`, `SpacesIntegrationTest`, `ProductIntegrationTest`, `ShoppingReceiptIntegrationTest`), each extending the shared `AbstractFreshKeepIntegrationTest` base (`@SpringBootTest(RANDOM_PORT)` + `@Testcontainers` + `@AutoConfigureMockMvc` + the `@Container @ServiceConnection` Postgres + `protected JdbcTemplate`/`MockMvc` + `@BeforeEach` clearing `product_storage_spot_history`). Each class groups its scenarios in `@Nested` classes and needs its own `@BeforeEach` cleanup (`repository.deleteAll()` / `jdbcTemplate` deletes) — leftover rows from one test break later ones. This is enforced by convention, not tooling. The shared base (identical `@TestPropertySource`/`classes`) means all these classes reuse one cached `ApplicationContext` and one Postgres container.
- **Transactional/event behavior per service** gets a dedicated `*IntegrationTest` class (full `@SpringBootTest` + `@Testcontainers`), stubbing unrelated beans with `@MockitoBean`.
- **`llm-eval` tests are excluded by default** (surefire `excludedGroups` in pom.xml). Two `@Nested` classes in `ShoppingReceiptIntegrationTest` (`ProcessNewShoppingReceipt`, `ReProcessShoppingReceiptWithFlaggedProducts`) exercise real Gemini + Ollama + Cloudinary end-to-end. To run one, you need all of: real credentials exported, local Ollama reachable on `localhost:11434`, receipt photos dropped into `src/test/resources/receipts` (gitignored — never commit them), and the group exclusion cleared:

  ```bash
  GOOGLE_GENAI_API_KEY=... CLOUDINARY_CLOUD_NAME=... CLOUDINARY_API_KEY=... CLOUDINARY_API_SECRET=... \
    ./mvnw test -Dtest='ShoppingReceiptIntegrationTest$ProcessNewShoppingReceipt' -DexcludedGroups=
  ```

  Quote the `$` in nested-class names. Missing prerequisites make these skip (JUnit `Assumptions`), not fail.
- **`JdbcTemplate` gotchas**: use `queryForObject(sql, Class<T>, args)` for typed scalars — `queryForMap` has no `Class<T>` overload. Postgres `DATE` columns come back as `java.sql.Date`; parse with `((java.sql.Date) v).toLocalDate()`.
- **History ordering**: `product_storage_spot_history.id` draws from the same sequence as Hibernate's pooled generator (`allocationSize=30`), so `ORDER BY id` is not insertion order — identify a new row by `new_storage_spot_id`.
- **`@MockitoSpyBean`**: stub with `doReturn(...).when(spy).method(any())`; `when(spy.method(any())).thenReturn(...)` actually invokes the real method (usually NPEs on the `any()` null).
- `TestFreshKeepApplication` boots the app locally against the Testcontainers Postgres — use it for manual poking without a real DB.

## Architecture

Modules under `src/main/java/com/isalvama/fresh_keep/modules/`: `account` (auth identity, JWT, security config), `user`, `admin` (admin dashboards/metrics), `space` (spaces, storage spots, invitations), `product`, `shopping_receipt`. Each module: `domain` (framework-free), `application` (`port/in` use cases + `command`s, `port/out`, `service`), `infrastructure` (`persistence/jpa`, `web`, `event`, per-topic `*_look_up` adapters).

Rules that recur in review:
- Domain entities: private constructors + named factories (`Account.createUser()`, `Account.reconstitute()`) with self-validating invariants; Lombok is used **only for accessors** (`@Getter`/`@Setter`/`@EqualsAndHashCode`), never for constructors/builders. Value objects are validating records.
- `Product` permits a `null` `price` (receipts may have no extractable price); every other product field is validated non-null. Null-guard price access when mapping (see issue #87).
- Services implement `port/in` interfaces and depend **only on `port/out` interfaces**, never on infrastructure classes. Cross-module reads follow the lookup-port pattern: the *consuming* module declares a `*LookUpPort` in its `port/out`; the *owning* module implements it under `infrastructure/<name>_look_up/` by delegating to its own use cases (e.g. `shopping_receipt`'s `SpaceLookUpPort` → `space`'s `SpaceLookUpAdapter`).
- Exceptions: `FreshKeepException` → `DomainException` (4xx caller-facing: plain / `UnauthorizedException` / `ForbiddenException` / `ConflictException` = 400/401/403/409) vs `InfrastructureException` (broken invariants → 5xx; AI subtypes map to 422/429/502/503). `ApplicationException` sits outside `FreshKeepException` → 500. Reuse this hierarchy; no raw `RuntimeException`. `GlobalExceptionHandler` (`shared/infrastructure/web/handler`) maps it to RFC7807 `ProblemDetail`; full tree in README §Exception hierarchy.
- Persistence adapters translate `DataAccessException` into `*PersistenceException`. `update` is update-only: `JpaShoppingReceiptRepositoryAdapter.update(...)` throws `ShoppingReceiptPersistenceException` when the id does not exist and **never inserts** — a silent upsert reuses `receipt_image_id` (`UNIQUE`) and aborts the whole transaction (`23505` → `25P02`).
- `shared/` holds `Role`, `Email`, the exception hierarchy, `GlobalExceptionHandler`, the AI adapters, Cloudinary image storage, and `shared/config/AppConfig` (`@EnableRetry` + `Clock` bean — inject `Clock`, never `Instant.now()`/`LocalDate.now()` directly in logic under test).
- AI: Gemini (`gemini-3.6-flash`) does receipt extraction (`GenAiShoppingReceiptProcessorAdapter`); Ollama (`llama3.1:latest`) does extraction review and product-moved expiration-date recalculation. AI calls retry on `AiRetryableException` (`@Retryable`); SDK failures are translated by `GenAiExceptionTranslator` into `AiRateLimited/AiRetryable/AiUnprocessableInput`.
- `agents/api_contract.md` documents the Auth/Space (incl. invitations)/Shopping Receipt/Product/Admin HTTP contracts (incl. JWT claim shape `sub/roles/accountId/userId/adminId`) for the frontend — keep it in sync when changing controllers, response DTOs, or the JWT.

## Auth/security gotchas (recurred bugs)

- `AppSecurityConfiguration` (`modules/account/infrastructure/security/config`) is stateless: `/api/v1/auth/register/admin` requires `ROLE_ADMIN`, rest of `/api/v1/auth/**` is public, everything else authenticated. **Matcher order matters** — the admin rule must be declared before the `/api/v1/auth/**` permitAll; this ordering bug has been re-fixed more than once. Keep the redundant `@PreAuthorize("hasRole('ADMIN')")` on `AuthController.registerAdmin` and on all `AdminController` endpoints as defense in depth.
- Registration endpoints return **no token** (deliberate): `User`/`Admin` aggregates are provisioned by `@TransactionalEventListener(phase = BEFORE_COMMIT)` — *not* `@Async` — so provisioning is atomic with `Account` creation, but identity (`userId`/`adminId`) can't be resolved inside the registration transaction (the listener hasn't run yet). `LoginService` resolves identity via `IdentityResolverService`. A client must call `login` after registering.
- Admin identity resolves at login via `AdminIdentityLookUpAdapter` (`modules/admin/infrastructure/admin_id_look_up/`, mirroring `user`'s adapter). It throws `AdminProvisioningPendingException` (→ 500) only when no `Admin` row exists for the account. The first admin comes from `AdminBootstrapRunner` (`ADMIN_BOOTSTRAP_EMAIL/PASSWORD`) or `register/admin`.
- `TokenRepositoryPort` has no adapter — tokens are neither persisted nor revocable, but per-request validation works (`JwtAuthenticationFilter`).

## Git / PR workflow

- Work merges through `dev`, not directly to `main`: feature branches are cut from `dev` and opened against `dev`; `dev` is then merged into `main`. The README's "Git workflow" section still claims PRs go to `main` — it is stale; trust the branch's base and `git log origin/dev..HEAD`.
- Branch names: `feat/<slug>`, `fix/<slug>`, `refactor/<slug>`, `docs/<slug>`, `config/<slug>`.

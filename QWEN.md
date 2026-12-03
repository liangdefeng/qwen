# QWEN.md

Context file for Qwen Code sessions working in `/home/liangdf/qwen`.

> Amended after scaffolding. Intent is preserved; anything describing a stack the code does not use
> has been corrected to match what is on disk and verified by `./mvnw clean verify`. Where the code
> does **not** yet meet a guardrail below, that is called out rather than glossed over.

# Project Context & Tech Stack

- **Language:** Java 25 (LTS) — compiled with `--release 25` (OpenJDK 25.0.5 here, `JAVA_HOME` unset). Records and text blocks are used idiomatically. JPA entities must stay ordinary mutable classes with a no-arg constructor; they cannot be records.
- **Framework:** Spring Boot **4.1.3** (Spring Framework 7.0.11) with Spring Web MVC, Spring Data JPA 4.1.3, Hibernate 7.4.15.Final and Jakarta Bean Validation.
- **Security:** **Spring Security 7.1.3** via `spring-boot-starter-security`. Stateless HTTP Basic against BCrypt hashes in the `users` table, authorized per endpoint by permission name. See **Access control** below.
- **Modules:** the reactor is **two independently deployable Spring Boot applications** — `api` (JPA models over REST, stateless Basic, no Vaadin) and `ui` (Vaadin Flow console, no database). They **share no code**: `ui` deliberately does not depend on the `api` jar, because that would put Hibernate and the entities on the console's classpath. The price is that `ui/dto` holds its own copies of the wire records, kept in step by hand.
- **UI:** **Vaadin Flow 25.3.7**, server-side Java only — no JS/TS is authored and **no Node, npm or Vite build is triggered** (`prepare-frontend` uses Vaadin's precompiled bundle; verified by the absence of `node_modules` and of any downloaded toolchain in `~/.vaadin`). Karibu Testing 2.8.0 drives the views headlessly so they can be covered. Vaadin 25 has **no `VaadinWebSecurity`** — use `http.with(VaadinSecurityConfigurer.vaadin(), v -> v.loginView(X.class))` — and its own `@PermitAll`/`@RolesAllowed` are gone in favour of `jakarta.annotation.security`.
- **Database:** **H2 2.4.240, in-memory.** Schema generated from entity annotations (`ddl-auto=create-drop`), seeded from `data.sql`. See **Database decisions** below for what was tried and rejected.
- **Build Tool:** Maven via the wrapper — `./mvnw` bootstraps Maven 3.10.0 into `~/.m2/wrapper`. No system Maven, no Gradle.
- **JSON:** **Jackson 3.1.8** — `jackson-databind`/`jackson-core` are 3.x (`tools.jackson.*`); `jackson-annotations` is still 2.21 (`com.fasterxml.jackson.annotation`).
- **Concurrency:** virtual threads enabled (`spring.threads.virtual.enabled=true`).
- **Coverage:** JaCoCo 0.8.16, wired into the build and **enforced at 100%** on every counter by `./mvnw verify`.
- **Containers:** **Podman 5.4.2, rootless (uid 1001), `crun` runtime, and `podman.socket` is `active`.** There is still **no Docker**, but the Docker-API socket works, so Testcontainers runs unaided. `DOCKER_HOST` is unset in the shell; `pom.xml` sets it for surefire instead. See **Testcontainers** under Testing Standards.

## Build & Test Commands

- **Compile & Package:** `./mvnw clean package -DskipTests` — produces `api/target/api-*.jar` and `ui/target/ui-*.jar`
- **Run All Tests:** `./mvnw test` — **297 tests, all passing** (269 in `api`, 28 in `ui`)
- **Run One Module:** `./mvnw -pl api test` or `./mvnw -pl ui test`
- **Run Single Test Class:** `./mvnw -pl api test -Dtest=ProductApiTest`
- **Tests + coverage gate:** `./mvnw verify` — runs both modules and **fails unless every counter is at 100% in each module separately**. This is the command to trust.
- **Start the API:** `./mvnw -pl api spring-boot:run -Dspring-boot.run.arguments=--server.port=8081`
- **Start the console:** `./mvnw -pl ui spring-boot:run -Dspring-boot.run.arguments="--server.port=8082 --app.api.base-url=http://localhost:8081"`. **Start the API first** — the console has no user store and authenticates every login against `GET /api/me`.
- **Every `/api/**` call needs credentials.** `data.sql` seeds `admin`/`admin-password`, `editor`/`editor-password` and `viewer`/`viewer-password` for humans, plus `ui-service`/`ui-service-password` (ADMIN) which the console uses for its data calls. The hashes are committed, so rotate before this goes anywhere real.
- Add `-B -ntp` for machine-readable output.
- **Port 8080 is permanently occupied** on this machine by an unrelated Tomcat service, so the API fails to start there. Use `--server.port=8081` **and** point the console's `--app.api.base-url` at it, since that defaults to 8080. Do not kill whatever holds 8080 — it is not part of this project.
- **Always run `clean` after deleting or renaming a file under `*/src/*/resources`.** Maven does not prune `target/`, so the stale copy stays on the classpath and keeps affecting builds. This caused a genuinely confusing failure here.

## Architecture & Package Structure

**Feature-per-aggregate**, not a layered `controller/`+`service/`+`repository/` tree, and the base
package is **`com.example.datamodel`**, not `com.example.project`. Each aggregate is one package with
the same six-part shape — copy it when adding an entity:

```
com.example.datamodel.<thing>/
├── <Thing>.java            JPA entity — never leaves the service layer
├── <Thing>Repository.java  extends JpaRepository; derived queries + @EntityGraph live here
├── <Thing>Service.java     @Transactional boundary, business rules, entity→DTO mapping
├── <Thing>Controller.java  REST endpoint, HTTP translation only — keep thin
├── <Thing>Request.java     record carrying the Bean Validation annotations
└── <Thing>Response.java    record with a package-private static from(entity) factory
```

`com.example.datamodel.api/` holds cross-cutting web concerns: `NotFoundException` (→ 404),
`ConflictException` (→ 409) and `ApiExceptionHandler`, the centralized `@RestControllerAdvice`.

`com.example.datamodel.persistence/` holds the cross-cutting JPA concerns, both `@MappedSuperclass`:
`AbstractEntity` (the `@Id` + identity generation every entity shares) and `AbstractAuditedEntity`
(extends it, adds `createdAt`/`updatedAt` and the `@PrePersist`/`@PreUpdate` callbacks; used by
`Product` and `User`). The column mapping is identical to declaring them inline — verified by dumping
Hibernate's DDL script. The timestamp pair was worth extracting on merit: both columns are `not null`,
so an entity that half-copied the callback would fail on insert instead of degrading quietly.

Eight aggregates exist today in `api` — `category/` and `product/` (`Category` one → `Product` many,
and `Product` one → `ProductSku` many), `customer/` and `order/` (`Order` many → one `Customer`, and
`Order` one → `OrderItem` many, each line pointing at a `Product`), plus the access-control set
`user/`, `role/`, `permission/`, `group/`
(`User` N ↔ N `Role` N ↔ N `Permission`, and `Group` N ↔ N `Role`). `ProductSku` and `OrderItem` are
not aggregates in their own right: they are children with no meaning outside their parent, and they
live in the parent's package rather than getting one of their own.
`com.example.datamodel.security/` is **not** an aggregate: it holds `SecurityConfig`,
`DatabaseUserDetailsService` and `SecurityUser`, and depends on `user`. Nor is
`com.example.datamodel.me/` — it is the `GET /api/me` endpoint the console logs in against.

**Group is the one association with no effect on authorization.** A group bundles roles, but nothing
links a *user* to a group, so joining a role to a group does not change what any user may do. That is
exactly what was asked for ("a role can be added to multiple groups, and a group can have multiple
roles"); adding `User` N ↔ N `Group` and folding group-derived roles into `SecurityUser` is the
obvious next step if groups are meant to grant access.

**`role/RoleResolver`** is shared by `user` and `group`: both need role ids resolved to entities with
a 404 naming the missing id. It exists because two byte-identical copies of that loop pushed the
project over SonarQube's duplication threshold.

**Dependency rule:** dependencies point one way only — `product` → `category`, `order` → `customer`,
`order` → `product`, `user` → `role` → `permission`, `security` → `user`. Never the reverse.
**Across** packages, only the owning side of each association is mapped (`Product.category`,
`User.roles`, `Role.permissions`); `Category` has no `products`, `Role` no `users`, `Permission` no
`roles`, `Customer` no `orders`. Adding an inverse collection across a package boundary creates a
cycle. **Within** a package the rule has nothing to bite on, so `Product` ↔ `ProductSku` and
`Order` ↔ `OrderItem` are mapped on both sides: the parent needs the collection to cascade and to
render, and the child needs the back-reference for the parent's `mappedBy` to resolve.

**`user/` breaks the six-part shape in one deliberate place:** it has *two* request records —
`UserCreateRequest` (password `@NotBlank`) and `UserUpdateRequest` (password optional; `null` means
keep the stored hash, so an account can be disabled or re-roled without knowing its password). A
single record with a conditionally-required field would push that rule into the service as an extra
branch. `UserResponse` has no password field of any kind.

**`order/` breaks it in two more:** it has a second request record, `OrderStatusRequest`, because
`PUT /api/orders/{id}/status` moves one field rather than replacing the resource — an order's lines
and snapshot prices are fixed at placement. And it has two entities, `Order` plus the child
`OrderItem`, so eight files rather than six. `product/` likewise has eight: `ProductSku` and
`ProductSkuRepository` are the child entity and its uniqueness queries.

## Access control

Stateless **HTTP Basic**; there is no session, no login endpoint and no token issuance. CSRF is
disabled and `SessionCreationPolicy.STATELESS` is set — safe precisely because nothing is stored
between requests.

- `DatabaseUserDetailsService` loads by username; `SecurityUser` adapts the entity to `UserDetails`.
  Defining that bean is what switches off Boot's generated in-memory password.
- Authorities are the union of everything a caller's roles grant: each permission name as-is
  (`product:write`) **and** each role name with a `ROLE_` prefix, de-duplicated. Only the permission
  form is used by `SecurityConfig` today; the `ROLE_` form exists so `hasRole(...)` would work.
- Authorization is **URL-level in `SecurityConfig`**, not `@PreAuthorize`. Chosen so the whole matrix
  reads in one place and a denial is answered by the filter chain rather than surfacing as an
  exception from inside a service transaction. For each resource the `GET` rule is declared *before*
  the catch-all `/**` rule — first match wins, and that ordering is what separates read from write.
- **The permission names live in two places with nothing tying them together:** string literals in
  `SecurityConfig` and rows in `data.sql`. Renaming one without the other silently locks everyone out
  of that endpoint. Extracting them into a shared constant is the obvious next step.
- **401 and 403 do not return `ProblemDetail`** — they are produced before the DispatcherServlet, so
  `ApiExceptionHandler` never sees them. Empty body; 401 carries `WWW-Authenticate: Basic`.
- **Unguarded, on purpose, for now:** nothing stops an admin deleting or disabling their own account
  or the last `ADMIN`. `/h2-console/**` is `permitAll` because Boot 4.1.3 registers no
  `SecurityFilterChain` for the console — fine locally, must go before deploying.

## Coding Conventions & Guardrails

- **DTOs & Immutability:** DTOs are Java `record`s. JPA entities are never exposed by controllers — they are mapped to response records inside the service transaction. No `@ConfigurationProperties` class exists yet; use a record when adding one.
- **Dependency Injection:** constructor injection exclusively in main code. `@Autowired` fields appear only in tests, which is conventional there.
- **Concurrency:** virtual threads are on for the blocking JDBC workload; prefer them over manual thread pools. Verified — request threads are `tomcat-handler-N`, not `http-nio-<port>-exec-N`.
- **Validation:** payloads are validated at the controller boundary with `@Valid` plus Jakarta constraints on the request records. Entities carry only JPA constraints, not Bean Validation ones. Passwords are `@Size(min = 8, max = 72)` — the ceiling is BCrypt's own, which silently ignores everything past the first 72 bytes, so it is enforced at the boundary instead of quietly truncating. Hashing happens in `UserService` via the injected `PasswordEncoder`; nothing else touches plaintext.
- **Database Migrations:** **guardrail not yet met.** The schema comes from annotations; there is no Flyway/Liquibase. Acceptable for the in-memory dev database, but versioned migrations must be added before any environment holding data that matters.
- **Error Handling:** every app-raised error returns a `ProblemDetail`. Note it implements **RFC 9457** (which obsoletes RFC 7807) — same class, newer spec number. `spring.mvc.problemdetails.enabled` is left at its default `false`, so framework-default errors (405, 500, …) still use Boot's standard `/error` body rather than a problem document. Nothing is swallowed silently. **401 and 403 are the known exception:** they come from the security filter chain before the DispatcherServlet, so they carry an empty body. Fixing that needs a custom `AuthenticationEntryPoint` and `AccessDeniedHandler` — a deliberate follow-up, not something to half-add.
- **Formatting:** Spring house style as generated by Initializr — **tabs** for indentation, `this.` prefix on instance field/method access, import order static → java → third-party → `org.springframework` → `com.example` → `jakarta`.

## Testing Standards

**297 tests across the two modules — 269 in `api`, 28 in `ui` — with 100% coverage on every JaCoCo counter in each.** The `api` tiers:

- **Unit Tests (111):** JUnit + Mockito (`@ExtendWith(MockitoExtension.class)`, BDDMockito `given/willReturn/then`) for service-layer logic **without loading the Spring context** — `CategoryServiceTest` (13), `ProductServiceTest` (17), `CustomerServiceTest` (11), `OrderServiceTest` (17), `PermissionServiceTest` (11), `RoleServiceTest` (13), `RoleResolverTest` (4), `GroupServiceTest` (12), `UserServiceTest` (13). `PasswordEncoder` is a mock here, so these assert hashing is *delegated*, not re-implement BCrypt.
- **API tests (118):** `@SpringBootTest` + `@AutoConfigureMockMvc` + `@Transactional` with MockMvc — `CategoryApiTest` (13), `ProductApiTest` (15), `CustomerApiTest` (14), `OrderApiTest` (18), `PermissionApiTest` (12), `RoleApiTest` (14), `GroupApiTest` (14), `UserApiTest` (18).
- **Repository slice tests (15):** `@DataJpaTest` — `ProductRepositoryTest` (6), `ProductSkuRepositoryTest` (3), `UserRepositoryTest` (6), covering the derived queries, paging, the `@PrePersist`/`@PreUpdate` timestamp callbacks, the database unique constraints behind the service pre-checks, and via `Hibernate.isInitialized` that the `@EntityGraph` declarations really do load eagerly instead of fanning out into N+1.
- **Security test (16):** `SecurityApiTest` — the 401/403/200 matrix end to end through the real filter chain, plus authority derivation and de-duplication.
- **Container tier (7):** `PostgresApiIntegrationTest` — see **Testcontainers** below.
- Plus `DataModelApiApplicationTests` (2): a context smoke test and `shouldBootstrapApplication_whenMainIsInvoked`.

The `ui` tiers:

- **Client tests:** `ApiClientTest` (7) uses `MockRestServiceServer` to assert what actually goes over the wire — the `Authorization` header, the `search` query parameter, request bodies, the paged envelope. `ApiAuthenticationProviderTest` (3) covers login success, rejection, and that the plaintext is not retained.
- **View tests:** `CategoryViewTest` (13), `HomeViewTest`, `LoginViewTest`, `MainLayoutTest`, `UiApplicationTests` (2). Karibu Testing drives the views in a mocked Vaadin session, so grids, dialogs, search and both API-failure paths are covered **without a browser**. See **Vaadin console** below for the two constraints this imposes on how a view may be written.
- **Security in tests:** the API test classes carry a class-level `@WithMockUser` granting only the authorities they need. **Do not "fix" a 401 by adding `@AutoConfigureMockMvc(addFilters = false)`** — that switches the filter chain off and silently stops testing authorization. `SecurityApiTest` deliberately has no class-level mock user, because its whole purpose is the rejections.
- **Naming:** `shouldExpectedBehavior_whenCondition` — applied to the Mockito unit tests, the container tier and `shouldBootstrapApplication_whenMainIsInvoked`. **The API, repository, security and context tests still use descriptive names** (e.g. `createsCategoryAndReturns201WithLocation`, `placesAnOrderSnapshottingThePriceAndTakingTheStock`); rename them when touching those files, or on request. The two styles are mixed and the exact split is deliberately not counted here — a previous precise count went stale within a week of being written.
- Tests activate the `test` profile (`@ActiveProfiles("test")`) → `src/test/resources/application-test.yml`.

### Coverage is enforced at 100%

JaCoCo 0.8.16 (confirmed to instrument Java 25 class files) is bound into the build: `prepare-agent`,
`report` at `test`, and a `check` at `verify` demanding **1.00** of INSTRUCTION, BRANCH, LINE, METHOD
and CLASS at BUNDLE level. `./mvnw verify` prints `All coverage checks have been met`. The HTML
report lands in `target/site/jacoco/index.html`.

- **There are no exclusions.** Instead of excluding the bootstrap class, `shouldBootstrapApplication_whenMainIsInvoked` calls `main` with `--spring.main.web-application-type=none` and its own `jdbc:h2:mem:bootstrap-probe` database. That isolation matters — a second context running `create-drop` against the shared `datamodel` database would wipe the schema other test contexts are using.
- **Current status:** **100% in both modules, zero missed** — `api` 3332/3332 instructions, 86/86 branches, 60/60 classes; `ui` 884/884 instructions, 12/12 branches, 18/18 classes. The gate is applied **per module**, so neither application hides behind the other's coverage.
- **Keep it at 100%:** new code ships with its test in the same change. `./mvnw verify` is the gate.
- **JaCoCo filters record accessors and generated `equals`/`hashCode`/`toString`** — verified by reading `jacoco.xml`, where a DTO record shows only `<init>` and its `from(...)`. Adding a record is therefore cheap. **Entity accessors are *not* filtered:** every getter and setter on an `@Entity` counts and must be reached by a test, so do not add a setter nothing calls. This is why `ProductSku` declares only `getCode()` and `setProduct(...)` — the two the service and the response mapping actually call. Repository interfaces are not counted at all (no code, and Spring Data's implementation is a runtime proxy).
- **Lambdas count as separate synthetic methods.** `() -> notFound(id)` is covered only if some test takes that branch; a `stream().filter(x -> …)` predicate is covered only if the stream is non-empty. This is exactly why `RoleService.resolvePermissions`, `UserService.resolveRoles`, `OrderResponse.from` and `ProductService.assertSkusAvailable` are plain `for` loops rather than streams — their branches are reachable without conjuring a non-empty stream.
- Three gaps here were non-obvious and are worth remembering: `@PreUpdate` only fires if the test actually **flushes** the update (the `@Transactional` API tests roll back without flushing, so the callback never ran); covering a controller's 404 path does **not** cover its happy path; and a `Hibernate.isInitialized` assertion is **worthless unless the test clears the persistence context first** — without `entityManager.clear()`, `findById` returns the very instance `save()` left behind, whose collection is already populated in memory, so the assertion passes whether or not the `@EntityGraph` exists. `ProductRepositoryTest` and `UserRepositoryTest` both clear now; `UserRepositoryTest` did not until 2026-12-04, and its three graph assertions were confirmed — by deleting every `@EntityGraph` from `UserRepository` and re-running — to pass vacuously before the fix.
- **The gate is independent of the container tier.** `./mvnw -pl api clean verify` passes identically with the PostgreSQL tests running (269 run, 0 skipped) and with them skipped (269 run, 7 skipped) — same counters, 3332/3332 instructions, 86/86 branches, 60/60 classes. Re-verified both ways on 2026-12-03. Force the skip path with `-Dtestcontainers.dockerHost=unix:///tmp/not-a-socket` when you need to prove it.

### Testcontainers

**Used and passing.** `PostgresApiIntegrationTest` (6 tests) runs the whole API against a real
`postgres:18-alpine` container via `@ServiceConnection`, proving the JPA mapping — including the
generated DDL for both many-to-many join tables, round-tripped `user → user_roles → role →
role_permissions → permission` — holds on PostgreSQL and not only on H2. The rest of the suite stays
on H2 so it remains fast.

Wiring, all in `pom.xml`:

- `testcontainers.dockerHost` defaults to `unix://${env.XDG_RUNTIME_DIR}/podman/podman.sock` and
  surefire exports it as `DOCKER_HOST`. Testcontainers only probes `/var/run/docker.sock` and the
  Docker Desktop paths, so it cannot find rootless Podman unaided. Override with
  `-Dtestcontainers.dockerHost=unix:///path/to/socket`.
- Dependencies: `spring-boot-testcontainers`, `testcontainers-junit-jupiter`,
  `testcontainers-postgresql` and the `postgresql` driver, all `test` scope. Boot 4.1.3 manages the
  versions; Testcontainers resolves to 2.0.5.

**Two prior assumptions here were wrong — do not repeat them:**

- `podman.socket` is **active**, so no manual `systemctl --user start` is needed. If the container
  tier ever skips unexpectedly, check `systemctl --user is-active podman.socket` first.
- **Ryuk does NOT need disabling under rootless Podman.** It starts and registers normally ("Ryuk
  started - will monitor and terminate Testcontainers containers on JVM exit"), and it does reap the
  containers even when the JVM is killed mid-run. Do not set `TESTCONTAINERS_RYUK_DISABLED`.

The class is guarded by `@EnabledIf("isContainerRuntimeAvailable")`, so with no runtime reachable it
is **skipped, not failed**. The image tag is pinned explicitly — the library's `DEFAULT_TAG` is
postgres 9.6.12.

### Test traps already paid for

- **Never create `src/test/resources/application.yml` (or `.properties`).** It *shadows* the main config instead of overriding it, silently dropping every main property from all tests. Profile-specific files load *in addition to* the main one — that is why `application-test.yml` exists. The only symptom is a stray `spring.jpa.open-in-view is enabled by default` warning.
- API tests share one persistence context with the code under test. To test a delete that should hit a foreign key, `entityManager.flush()` then `clear()` first — otherwise Hibernate's pre-flush transience check fires `TransientPropertyValueException` before the constraint does. After a request that fails at flush time, `clear()` again before querying, because the failed statement is still queued and auto-flush re-runs it.
- `jsonPath` parses numbers as `Integer` — compare ids with `id.intValue()`. The same trap bites harder when reading the body directly: `Long id = JsonPath.read(body, "$.id")` throws `ClassCastException`, because JsonPath hands back an `Integer`. Read into a `Number` and call `.longValue()`.
- `data.sql` bypasses `@PrePersist`, so it must set `created_at`/`updated_at` explicitly; both columns are `not null`.
- **`data.sql` is not covered by any test** — the `test` profile sets `spring.sql.init.mode=never`. A broken seed script passes `./mvnw clean verify` green. Verify it by actually starting the app and driving it with `curl`; the access-control seed was checked that way (all four accounts, plus the 401/403/201 matrix).
- **Jackson serializes nulls by default**, so `jsonPath("$.description").doesNotExist()` fails on a null field — it is present with value `null`. Use a null matcher, or assert against the entity instead.
- **A container-element validation failure is reported under an indexed key.** For `List<@NotBlank String> skus`, a blank second element produces `errors["skus[1]"]`, not `errors.skus`. `jsonPath("$.errors.skus[1]")` does not resolve it either — read the raw body, or use bracket notation.
- **Never put a to-many association in the `@EntityGraph` of a paged finder.** Hibernate applies `firstResult`/`maxResults` to the *joined* rows and then de-duplicates in memory (warning `HHH90003004`), so a page of two comes back holding one entity. `Product.skus` and `Order.items` are therefore `@BatchSize` and lazy on the paged finders, and only in the `findById` graph where nothing is paged. `ProductRepositoryTest.pagedFindReturnsFullPagesEvenThoughEachProductHasSeveralSkus` exists to catch a regression.
- **Hibernate orders entity inserts *before* collection removes.** Replacing a child set by `clear()` + re-`add()` therefore violates a unique constraint on any code present in both the old and new set: the new row is inserted while the old one still exists. `ProductService.replaceSkus` calls `flush()` between the clear and the re-add for exactly this reason. Verified against the running app, not just under MockMvc — a PUT retaining `HW-0001` while swapping its siblings returns 200.

## Static analysis (SonarQube)

`sonar-maven-plugin` 5.9.0.7382 is declared in `pom.xml` but **bound to no phase**, so ordinary
builds are unaffected. Run it explicitly:

```bash
./mvnw clean verify sonar:sonar -Dsonar.token=$SONAR_TOKEN
```

`verify` must come first — the scanner reads `target/site/jacoco/jacoco.xml` and reports 0% coverage
without it. `sonar.host.url`, `sonar.projectKey`, `sonar.java.source` and that report path are pom
properties; **the token is not**, so pass it on the command line or via `SONAR_TOKEN`. `.sonar/` is
gitignored.

A local server runs fine under Podman: `podman run -d --name sonarqube -p 9000:9000
docker.io/library/sonarqube:community`. No separate database is needed (embedded H2 suffices), and
`vm.max_map_count` here is already 1048576, well past the 262144 Elasticsearch wants — so no root
sysctl change. First boot took ~210s to reach `UP` when the container was recreated on 2026-12-02;
then change the `admin`/`admin` password via `/api/users/change_password` and mint a token via
`/api/user_tokens/generate`.

Last scan (Community Build 26.11.0.134175, 2026-12-02, after the 4.1.3 bump): reliability,
maintainability and security-review ratings **A**, security rating **A**; 0 bugs, 0 vulnerabilities,
0 code smells, 0 hotspots; 100% coverage; duplication **2.3%** overall (`api` 3.2%, `ui` 0.0%);
**0 open issues, 1 Accepted**.

- **The one finding is `java:S4502`** on `csrf(AbstractHttpConfigurer::disable)` at
  `SecurityConfig.java:42`, CRITICAL, typed `VULNERABILITY` — **Accepted, not fixed**, with the
  justification recorded both in the code comment above the call and as a comment on the issue.
  CSRF defends ambient authority — a session cookie a browser replays automatically on a forged
  cross-site request. This API is `STATELESS` with HTTP Basic and sets no cookie, so a cross-site
  request carries nothing to forge. Revisit it the moment cookie- or session-based auth is introduced.
- **Do not "fix" S4502 by re-enabling CSRF** without changing the authentication model first.
  Measured on 2026-12-02: it fails **63 of 195 `api` tests**, every one a 403 where a success or a
  specific error was expected. It would also break the console's write path, because `ui`'s
  `ApiClient` issues `post`/`put`/`delete` carrying no CSRF token — and the `ui` tests cannot catch
  that, since they mock the API with `MockRestServiceServer`. The session-based `ui` module *does*
  keep CSRF enabled, via `VaadinSecurityConfigurer`; that is the only place here it applies.
- **The acceptance was briefly lost, and how.** The container was recreated on 2026-12-02 to obtain a
  scan token, and the marking lived in the old container's database — so for one scan the finding was
  open and the security rating read **D**. It has been re-accepted with
  `POST /api/issues/do_transition` and `transition=accept`, which the API stores as resolution
  `WONTFIX` while the UI labels it Accepted and the metric is `accepted_issues`. `podman rm`
  *without* `-v` left the old data volume on disk, orphaned: `7f3ebe4a…` (`/opt/sonarqube/data`).
- **The default "Sonar way" gate scores *new code* only.** On a first analysis there is no baseline,
  so every `new_*` condition reads 0 and the gate returns `OK` trivially — the badge proves nothing
  on its own. Read the overall measures. Confirmed live on 2026-12-02: recreating the container made
  that scan a first analysis, and the gate returned `OK` while the overall security rating was D.
- Duplication here was **entirely JPA entity boilerplate**, never the CRUD services that look
  similar. Check `/api/measures/search` per file before refactoring: the controllers and services
  that share a shape do not trip the 100-token CPD threshold, and inventing an abstraction for them
  would be churn.

## Vaadin console (`ui` module)

Server-side **Vaadin Flow 25.3.7**. No JS/TS is authored and **no Node, npm or Vite build runs** —
`prepare-frontend` uses Vaadin's precompiled bundle, verified by the absence of `node_modules` and of
any downloaded toolchain in `~/.vaadin`. The ~460 files under `ui/src/main/frontend/generated/` are
Vaadin's own client-side resources (Vaadin 25 does bundle React for its router outlet); they are
gitignored and excluded from the Sonar scan via `sonar.exclusions`.

- **The console has no database.** It authenticates a login by presenting the submitted credentials
  to `GET /api/me` over Basic (`ApiAuthenticationProvider`); a 200 means they are valid. The password
  is used for that one call and then dropped — the returned token carries no credentials, so no
  plaintext ever reaches the session.
- **Data calls use a shared `ui-service` account** (ADMIN), configured in `app.api.*`. The
  consequence matters: the API sees one identity for all console traffic, so its per-user permission
  matrix does *not* constrain console users. `@RolesAllowed` on each view is what does, which makes
  it load-bearing rather than decorative. **That denial is not yet verified at runtime** — Vaadin
  serves the same bootstrap HTML to every authenticated caller and applies navigation access control
  during the UIDL round-trip, so `curl` cannot observe it. It needs a Karibu test using
  `MockVaadin.login(...)` with a READER-only principal.
- **Two coverage-driven constraints on `CrudView`:** columns must be declared with *method
  references* (`CategoryResponse::name`), which compile to a direct method handle and add no
  synthetic method for JaCoCo to require a test for — lambdas would; and row actions go on the
  toolbar, never in a per-row `ComponentRenderer`, whose lambda only runs when a real browser renders
  the row. Dialog buttons belong in the dialog *body*, not its footer: the footer is not a
  `Component` parent and is invisible to a headless component-tree walk.
- **Only `CategoryView` exists.** Product, Customer, Order, User, Role, Permission and Group still
  need views. `CrudView` always sends a `?search=` parameter, and only `CategoryRepository.search`
  and `CustomerRepository.search` accept one — the other list endpoints need it added first.
- **Never yet run together.** Each module is green in isolation, but the two applications have not
  been started side by side, so the console logging in against a live API is untested. Do that before
  trusting the split.

## Spring Boot 4 gotchas (verified here — do not assume Boot 3 knowledge applies)

- **Starters were renamed.** `pom.xml` uses `spring-boot-starter-webmvc` (not `-web`), plus `spring-boot-starter-webmvc-test`, `spring-boot-starter-data-jpa-test`, `spring-boot-starter-validation-test` and `spring-boot-h2console`. **`spring-boot-starter-test` does not exist in Boot 4.**
- **The security starters kept their names but gained a `-test` variant:** `spring-boot-starter-security` and `spring-boot-starter-security-test`. The latter is what pulls in `spring-security-test` (giving `@WithMockUser`, `httpBasic()`, `user()`); `spring-security-test` is not declared directly. Both confirmed present in the Boot 4.1.3 BOM, which pins Spring Security **7.1.3**.
- **Boot 4.1.3's `H2ConsoleAutoConfiguration` defines no `SecurityFilterChain`** — verified with `javap`: it declares only `h2Console()` and `h2ConsoleLogger()`. So adding Spring Security breaks the console unless `SecurityConfig` permits `/h2-console/**` itself, disables CSRF and sets `frameOptions(SAME_ORIGIN)`. All three are needed.
- **Spring Security 7 DSL is intact** (`authorizeHttpRequests`, `httpBasic(Customizer.withDefaults())`, `csrf(AbstractHttpConfigurer::disable)`, `sessionManagement`). One genuine change: `UserDetails.isAccountNonExpired()`, `isAccountNonLocked()`, `isCredentialsNonExpired()` and `isEnabled()` are now **default methods**, so a `UserDetails` adapter only has to implement `getAuthorities`, `getPassword` and `getUsername`.
- **Test annotations moved.** `@DataJpaTest` → `org.springframework.boot.data.jpa.test.autoconfigure`; `@AutoConfigureMockMvc`/`@WebMvcTest` → `org.springframework.boot.webmvc.test.autoconfigure`; `@AutoConfigureTestDatabase` → `org.springframework.boot.jdbc.test.autoconfigure`. Only `@SpringBootTest` kept its old package.
- **Config metadata is split across module jars.** `spring.jpa.*` lives in `spring-boot-jpa`/`spring-boot-hibernate`/`spring-boot`, `spring.mvc.*` in `spring-boot-webmvc` — not in `spring-boot-autoconfigure`. Grepping only the autoconfigure jar wrongly suggests a property was removed. To check one: `./mvnw dependency:build-classpath -Dmdep.outputFile=/tmp/cp.txt`, then scan `META-INF/spring-configuration-metadata.json` across every jar.
- **`spring.h2.console.*` kept its name** even though the starter became `spring-boot-h2console`.
- **`PagedModel` has no static `wrap()`** in Spring Data 4.1.3 — use `new PagedModel<>(page)`. It serializes as `{"content":[...],"page":{"size","number","totalElements","totalPages"}}`. Don't return a raw `Page` from a controller.
- **Spring Initializr emitted a broken parent version when this project was scaffolded.** It generated `<version>4.1.2.RELEASE</version>`, which 404s on Maven Central; the real artifact was `4.1.2`. Symptom: "Non-resolvable parent POM" on a brand-new skeleton — check for a stray `.RELEASE` suffix first. Not re-verified against later Initializr releases.

## Database decisions

- **H2 in-memory** is the dev database: rebuilt from annotations and re-seeded from `data.sql` on every start, so nothing survives a restart. For persistence across runs use `jdbc:h2:file:./data/datamodel`.
- **SQLite was tried and rejected.** Hibernate's community `SQLiteDialect` emits a *table-level* `primary key (id)` instead of SQLite's inline `INTEGER PRIMARY KEY` rowid alias, so identity columns never auto-generate: inserts land with `NULL` ids and Hibernate reads those rows back as `null` entities. Symptoms were NPEs inside `Page.getContent()`, `404` instead of `204` on delete, and a missing `409`. Do not retry SQLite without addressing that.
- **PostgreSQL is exercised in tests but is not a runtime target.** `PostgresApiIntegrationTest` runs the whole API against a containerized `postgres:18-alpine`, which is what proves the mapping and the generated join-table DDL are not H2-specific. There is still **no PostgreSQL server installed locally, no `postgres` profile and no Flyway/Liquibase** — H2 remains the dev default by explicit choice. Adopting PostgreSQL for real means the driver at `runtime` scope, a profile, and versioned migrations.
- **Uniqueness** of `Category.name`, `ProductSku.code`, `Customer.email`, `Permission.name`, `Role.name`, `Group.name` and `User.username` is enforced twice: a service pre-check returning a readable 409, plus a database unique constraint as backstop. `Product.sku` became `ProductSku.code` when a product grew a collection of SKUs; the guarantee is unchanged and is still **global**, not per-product.
- `CategoryService.delete`, `PermissionService.delete` and `RoleService.delete` call `flush()` after `deleteById`. **This is load-bearing, not noise** — without it the foreign-key violation surfaces at commit time, after a 204 has already been written, and the client gets a 500 instead of a 409. `UserService.delete` deliberately does **not**: nothing foreign-keys onto `users`, so there is no violation to surface.
- **`LAZY` associations plus `@EntityGraph` on the finders** is the pattern for avoiding N+1: `ProductRepository` on `category`; `RoleRepository` on `permissions`; `UserRepository` on `roles` — and on `{"roles", "roles.permissions"}` for `findByUsername`, which is the lookup Spring Security performs on *every* authenticated request, so a missing graph there costs one query per role and one per permission per request. `UserRepositoryTest` asserts the graphs with `Hibernate.isInitialized`, because a silently dropped `@EntityGraph` is a performance regression no functional test would catch.

## Additional References

- @pom.xml
- @src/main/resources/application.yml
- @src/main/resources/application-local.yml
- @src/test/resources/application-test.yml
- @README.md — API reference, endpoint tables, error shapes, quick tour

## Guidance for future sessions

1. **Commit after verified work; never push.** Once a change builds and the tests pass, stage the files belonging to that change and commit with a conventional-commit message (`feat:`, `fix:`, `test:`, `docs:`, `build:`, `refactor:`). Stage only paths that belong to the change — no `git add -A` when unrelated edits are present. **Never `git push` unless explicitly asked.** A remote *is* configured — `origin` is `https://github.com/liangdefeng/qwen.git`, branch `master` — and **something outside these sessions pushes to it**: `origin/master`'s reflog records pushes on 2026-12-02, 2026-12-03 and 2026-12-04 that no assistant ran, so local commits can reach GitHub without you pushing them. Check with `git rev-list --left-right --count origin/master...master`, which reads local refs only. Do not run a networked git command (`push`, `fetch`, `ls-remote`) from the assistant shell: `origin` is HTTPS, so git prompts for credentials and the shell hangs until the timeout.
2. **`com.example.datamodel` and the `data-model-api` artifact id are Initializr placeholders.** Renaming touches every source file plus `pom.xml` — confirm first.
3. **Verify Boot 4 APIs empirically instead of recalling Boot 3.** Inspect the jars (`javap`, or `zipfile` over the dependency classpath) before relying on a class, annotation or property. Several plausible guesses were wrong — the H2 console's missing `SecurityFilterChain` and the `-test` starter variants were both found this way.
4. **Now present:** Spring Security (HTTP Basic + RBAC), a Testcontainers tier, a Vaadin Flow console in a second module, and a checked-in OpenAPI 3.1 document at `swagger/openapi.yaml`. **Still absent, and not to be added unprompted:** Actuator, any OpenAPI/Swagger **build dependency**, observability, and Flyway/Liquibase migrations. The spec was generated by adding springdoc temporarily and then removing it, so the reactor still has no Swagger dependency — read `swagger/README.md` before re-adding one, and note the committed spec can drift silently. Seven of the eight model screens are still unwritten — only `CategoryView` exists, so Product, Customer, Order, User, Role, Permission and Group all still need one; see **Vaadin console**.
5. **Re-verify after changing the build.** `./mvnw clean verify` is the source of truth (it also enforces the 100% coverage gate) — don't report success without running it.
6. **Keep this file true.** When a verified fact changes — test counts, tiers, local tooling, a dependency — update it in the same change, and delete superseded claims rather than leaving both. Editing this file is a self-modification and needs the user's explicit approval; if it is blocked, say so and ask rather than routing around it via another file.

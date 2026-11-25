# data-model-api

A Java 25 / Spring Boot 4 service that defines JPA data models and exposes them over a REST API.
It ships with a small but complete example domain — `Category` (one) to `Product` (many) — that
demonstrates the full pattern end to end: entity, repository, service, DTO, controller, validation,
error handling and tests. Replace those two entities with your own to build out the real model.

Every endpoint is protected by **role-based access control**: a `User` ↔ `Role` ↔ `Permission`
model, authenticated over HTTP Basic against BCrypt hashes in the database, and authorized per
endpoint by the permission names a caller's roles grant. See [Access control](#access-control).

## Stack

| Component        | Version            |
| ---------------- | ------------------ |
| Java             | 25 (built with `--release 25`) |
| Spring Boot      | 4.1.2              |
| Spring Framework | 7.0.10             |
| Spring Security  | 7.1.2              |
| Spring Data JPA  | 4.1.2              |
| Hibernate        | 7.4.13.Final       |
| Jackson          | 3.1.7              |
| H2               | 2.4.240            |
| PostgreSQL (tests) | 18-alpine, via Testcontainers 2.0.5 |
| Tomcat (embedded)| 10.1.60            |
| JUnit Jupiter    | 6.0.3              |
| Maven            | 3.10.0 (via wrapper) |

No system-wide Maven or Java toolchain install is required beyond a JDK 25 — `./mvnw` downloads
Maven on first use.

## Build and run

```bash
./mvnw spring-boot:run                                        # run the API
./mvnw spring-boot:run -Dspring-boot.run.profiles=local       # run with SQL logging
./mvnw test                                                   # run the 158 tests
./mvnw test -Dtest=ProductApiTest                             # run a single test class
./mvnw clean package -DskipTests                              # build target/data-model-api-0.0.1-SNAPSHOT.jar
./mvnw clean verify                                           # full build with tests + 100% coverage gate
java -jar target/data-model-api-0.0.1-SNAPSHOT.jar
```

> **Port 8080 is already taken on this machine** by an unrelated Tomcat service. Run on another
> port with `./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=8081`, or
> `java -jar target/*.jar --server.port=8081`.

Configuration lives in `src/main/resources/application.yml`. The `local` profile
(`application-local.yml`) only adds developer diagnostics — formatted SQL and `DEBUG` logging for
`com.example.datamodel` — so the app is fully runnable with no profile at all.

Request handling runs on **virtual threads** (`spring.threads.virtual.enabled=true`), which suits the
blocking JDBC workload here. Verified by the request threads being named `tomcat-handler-N` rather
than Tomcat's platform-thread `http-nio-<port>-exec-N`.

The database is in-memory H2: the schema is generated from the entity annotations on every start
(`ddl-auto=create-drop`) and re-seeded from `src/main/resources/data.sql`, giving 3 categories,
7 products, 10 permissions, 3 roles and 3 users to work with immediately. Nothing survives a
restart. To keep data between runs, point `spring.datasource.url` at `jdbc:h2:file:./data/datamodel`;
for a real database, change that URL and add the matching driver dependency.

### Development accounts

`data.sql` seeds three accounts so the API is usable straight after startup. **Rotate or delete them
before this configuration reaches anywhere that matters** — the hashes are committed, and so is the
plaintext they correspond to.

| Username | Password           | Role               | Can do |
| -------- | ------------------ | ------------------ | ------ |
| `admin`  | `admin-password`   | `ADMIN`            | everything, including user and role administration |
| `editor` | `editor-password`  | `CATALOGUE_EDITOR` | read and write categories and products |
| `viewer` | `viewer-password`  | `READER`           | read categories and products only |

```bash
curl -s -u viewer:viewer-password http://localhost:8081/api/products   # 200
curl -s -u viewer:viewer-password -X POST http://localhost:8081/api/products \
     -H 'Content-Type: application/json' -d '{...}'                    # 403
```

The H2 web console is enabled at `/h2-console` (JDBC URL `jdbc:h2:mem:datamodel`, user `sa`, empty
password). It is explicitly `permitAll` in `SecurityConfig`, because Boot 4.1.2 registers no
`SecurityFilterChain` of its own for the console; that exemption, plus disabled CSRF and
`frameOptions(SAME_ORIGIN)`, is what keeps it working. Close it off before deploying.

## Data model

```
Catalogue:       Category 1 ────< N Product

Access control:  User  N >────< N Role  N >────< N Permission
                 Group N >────< N Role
```

A group bundles roles, many-to-many in both directions: a group holds several roles, and one role
can belong to several groups.

Every entity extends `AbstractEntity`, which supplies the `id` column; `Product` and `User` extend
`AbstractAuditedEntity`, which adds `created_at`/`updated_at` and the `@PrePersist`/`@PreUpdate`
callbacks. Both live in `com.example.datamodel.persistence` and are `@MappedSuperclass`, so the
generated schema is unchanged — the column names, types and constraints in the tables below were
re-verified by dumping Hibernate's DDL script after the refactor.

**`categories`**

| Column      | Type         | Constraints            |
| ----------- | ------------ | ---------------------- |
| `id`        | `BIGINT`     | PK, identity           |
| `name`      | `VARCHAR(100)` | not null, unique     |
| `description` | `VARCHAR(500)` |                     |

**`products`**

| Column            | Type           | Constraints                          |
| ----------------- | -------------- | ------------------------------------ |
| `id`              | `BIGINT`       | PK, identity                         |
| `sku`             | `VARCHAR(64)`  | not null, unique                     |
| `name`            | `VARCHAR(200)` | not null                             |
| `description`     | `VARCHAR(1000)`|                                      |
| `price`           | `DECIMAL(12,2)`| not null                             |
| `quantity_in_stock` | `INT`        | not null                             |
| `category_id`     | `BIGINT`       | not null, FK → `categories(id)`      |
| `created_at`      | `TIMESTAMP`    | not null, set on insert              |
| `updated_at`      | `TIMESTAMP`    | not null, set on insert and update   |

The relationship is mapped on the owning side only (`Product.category`, `@ManyToOne`, `LAZY`).
`Category` deliberately holds no collection of products, which keeps the `category` and `product`
packages free of a dependency cycle.

### Access-control tables

**`users`**

| Column          | Type           | Constraints                       |
| --------------- | -------------- | --------------------------------- |
| `id`            | `BIGINT`       | PK, identity                      |
| `username`      | `VARCHAR(100)` | not null, unique                  |
| `password_hash` | `VARCHAR(100)` | not null — BCrypt output, never plaintext |
| `enabled`       | `BOOLEAN`      | not null                          |
| `created_at`    | `TIMESTAMP`    | not null, set on insert           |
| `updated_at`    | `TIMESTAMP`    | not null, set on insert and update |

**`roles`**

| Column        | Type          | Constraints            |
| ------------- | ------------- | ---------------------- |
| `id`          | `BIGINT`      | PK, identity           |
| `name`        | `VARCHAR(50)` | not null, unique       |
| `description` | `VARCHAR(500)`|                        |

**`permissions`**

| Column        | Type            | Constraints            |
| ------------- | --------------- | ---------------------- |
| `id`          | `BIGINT`        | PK, identity           |
| `name`        | `VARCHAR(100)`  | not null, unique — `resource:action` |
| `description` | `VARCHAR(500)`  |                        |

**`user_roles`** and **`role_permissions`** are the two join tables, each a pair of non-null foreign
keys. Both `@ManyToMany` associations are mapped on one side only — `User.roles` and
`Role.permissions` — and neither `Role` nor `Permission` holds an inverse collection, for the same
reason `Category` holds no products: it keeps the package dependency graph acyclic
(`user` → `role` → `permission`).

## API

All responses are JSON. List endpoints return a Spring Data `PagedModel`:

```json
{ "content": [ ... ], "page": { "size": 20, "number": 0, "totalElements": 7, "totalPages": 1 } }
```

Paging and sorting use the standard query parameters: `page` (0-based), `size`, `sort=property,asc|desc`.

### Authentication and authorization

Every `/api/**` endpoint requires authentication. The scheme is **stateless HTTP Basic**: send
`Authorization: Basic base64(username:password)` on each request. There is no session, no cookie and
no CSRF token — `SecurityConfig` sets `SessionCreationPolicy.STATELESS` and disables CSRF, which is
safe precisely because nothing is stored between requests.

Credentials are checked against the `users` table by `DatabaseUserDetailsService`, which compares
the supplied password to the stored **BCrypt** hash. A disabled account is rejected before its
password is even compared.

Once authenticated, a caller's authorities are the union of everything their roles grant: each
permission name as-is (`product:write`) and each role name with a `ROLE_` prefix (`ROLE_ADMIN`).
Duplicate permissions collapse. `SecurityConfig` then requires a specific permission per endpoint:

| Request | Required permission |
| ------- | ------------------- |
| `GET /api/categories`, `GET /api/categories/{id}` | `category:read` |
| any other `/api/categories/**` | `category:write` |
| `GET /api/products`, `GET /api/products/{id}` | `product:read` |
| any other `/api/products/**` | `product:write` |
| `GET /api/permissions`, `GET /api/permissions/{id}` | `permission:read` |
| any other `/api/permissions/**` | `permission:write` |
| `GET /api/roles`, `GET /api/roles/{id}` | `role:read` |
| any other `/api/roles/**` | `role:write` |
| `GET /api/users`, `GET /api/users/{id}` | `user:read` |
| any other `/api/users/**` | `user:write` |
| `/h2-console/**` | none (`permitAll`) |
| anything else | authenticated |

The `GET` rule is declared before the catch-all `/**` rule for each resource, and Spring Security
applies the first match — that ordering is what separates reads from writes.

Failures return **401** (missing or bad credentials, with a `WWW-Authenticate: Basic` challenge) or
**403** (authenticated but lacking the permission). Note these two come from the security filter
chain with an empty body, not from `ApiExceptionHandler` — see [Notes](#notes).

### Categories

| Method | Path                | Success | Notes |
| ------ | ------------------- | ------- | ----- |
| GET    | `/api/categories`   | 200     | paged, sorted by `name` by default |
| GET    | `/api/categories/{id}` | 200  | |
| POST   | `/api/categories`   | 201     | `Location` header points at the new resource |
| PUT    | `/api/categories/{id}` | 200  | full replacement |
| DELETE | `/api/categories/{id}` | 204  | 409 if products still reference it |

### Products

| Method | Path                | Success | Notes |
| ------ | ------------------- | ------- | ----- |
| GET    | `/api/products`     | 200     | paged; optional `?categoryId=` filter |
| GET    | `/api/products/{id}`| 200     | |
| POST   | `/api/products`     | 201     | `Location` header points at the new resource |
| PUT    | `/api/products/{id}`| 200     | can move the product to another category |
| DELETE | `/api/products/{id}`| 204     | |

### Users

| Method | Path             | Success | Notes |
| ------ | ---------------- | ------- | ----- |
| GET    | `/api/users`     | 200     | paged, sorted by `username` by default |
| GET    | `/api/users/{id}`| 200     | |
| POST   | `/api/users`     | 201     | `password` required; stored as a BCrypt hash |
| PUT    | `/api/users/{id}`| 200     | full replacement; omit `password` to keep the existing hash |
| DELETE | `/api/users/{id}`| 204     | |

### Roles

| Method | Path             | Success | Notes |
| ------ | ---------------- | ------- | ----- |
| GET    | `/api/roles`     | 200     | paged, sorted by `name` by default |
| GET    | `/api/roles/{id}`| 200     | |
| POST   | `/api/roles`     | 201     | `permissionIds` required (may be empty) |
| PUT    | `/api/roles/{id}`| 200     | replaces the whole permission set |
| DELETE | `/api/roles/{id}`| 204     | 409 if users still hold the role |

### Permissions

| Method | Path                  | Success | Notes |
| ------ | --------------------- | ------- | ----- |
| GET    | `/api/permissions`    | 200     | paged, sorted by `name` by default |
| GET    | `/api/permissions/{id}`| 200    | |
| POST   | `/api/permissions`    | 201     | |
| PUT    | `/api/permissions/{id}`| 200    | |
| DELETE | `/api/permissions/{id}`| 204    | 409 if roles still grant it |

Request bodies:

```json
// POST/PUT /api/categories
{ "name": "Hardware", "description": "Physical devices" }

// POST/PUT /api/products
{ "sku": "HW-0001", "name": "Mechanical Keyboard", "description": "Tenkeyless",
  "price": 89.99, "quantityInStock": 42, "categoryId": 1 }

// POST /api/permissions
{ "name": "product:read", "description": "Read products" }

// POST /api/roles
{ "name": "CATALOGUE_EDITOR", "description": "Maintains the catalogue",
  "permissionIds": [1, 2, 3, 4] }

// POST /api/users  (password required)
{ "username": "editor", "password": "editor-password", "enabled": true, "roleIds": [2] }

// PUT /api/users/{id}  (password omitted = keep the existing hash)
{ "username": "editor", "enabled": false, "roleIds": [2] }
```

Passwords must be 8–72 characters. The upper bound is BCrypt's own: it silently ignores everything
past the first 72 bytes, so the limit is enforced at the boundary rather than quietly truncating.
The plaintext is hashed in `UserService` and never stored, logged or returned.

Product responses flatten the category to `categoryId` and `categoryName` so clients need no second
round trip:

```json
{ "id": 1, "sku": "HW-0001", "name": "Mechanical Keyboard", "description": "Tenkeyless layout",
  "price": 89.99, "quantityInStock": 42, "categoryId": 1, "categoryName": "Hardware",
  "createdAt": "2026-11-14T15:15:11.127829Z", "updatedAt": "2026-11-14T15:15:11.127829Z" }
```

User and role responses flatten their associations to names, and a user response has no password
field at all:

```json
{ "id": 2, "username": "editor", "enabled": true, "roles": ["CATALOGUE_EDITOR"],
  "createdAt": "2026-11-21T13:16:52.984927Z", "updatedAt": "2026-11-21T13:16:52.984927Z" }

{ "id": 2, "name": "CATALOGUE_EDITOR", "description": "Maintains the catalogue",
  "permissions": ["category:read", "category:write", "product:read", "product:write"] }
```

### Quick tour

```bash
B=http://localhost:8081
A='-u admin:admin-password'        # ADMIN
V='-u viewer:viewer-password'      # READER

curl -s "$B/api/categories"                                  # 401 — no credentials
curl -s $V "$B/api/products?categoryId=1&size=5"             # 200
curl -s $V -X POST "$B/api/categories" \
     -H 'Content-Type: application/json' \
     -d '{"name":"Furniture","description":"Desks"}'         # 403 — no category:write
curl -s $A -X POST "$B/api/categories" \
     -H 'Content-Type: application/json' \
     -d '{"name":"Furniture","description":"Desks"}'         # 201
curl -s $A -X DELETE "$B/api/categories/1"                   # 409 while products reference it
curl -s $A "$B/api/users"                                    # 200, admin-only
```

### Errors

Every error the application raises is an RFC 9457 problem document, produced by `ApiExceptionHandler`:

| Status | Cause |
| ------ | ----- |
| 400 | Bean Validation failure — the body adds an `errors` object keyed by field |
| 404 | No row matches the id, or a referenced category, permission or role does not exist |
| 409 | Duplicate `Category.name`, `Product.sku`, `Permission.name`, `Role.name` or `User.username`, or a delete that violates a foreign key |

```json
{ "title": "Bad Request", "status": 400, "detail": "One or more request fields are invalid.",
  "instance": "/api/categories", "errors": { "name": "must not be blank" } }
```

**401 and 403 are the exception.** They are produced by the security filter chain, which runs before
the DispatcherServlet, so they never reach `ApiExceptionHandler` and carry an empty body (401 adds a
`WWW-Authenticate: Basic` challenge). Making them problem documents too would mean a custom
`AuthenticationEntryPoint` and `AccessDeniedHandler` — a deliberate follow-up rather than something
this change silently half-does.

## Project layout

```
src/main/java/com/example/datamodel/
├── DataModelApiApplication.java
├── api/                  # cross-cutting web concerns
│   ├── ApiExceptionHandler.java
│   ├── ConflictException.java
│   └── NotFoundException.java
├── persistence/          # cross-cutting JPA concerns
│   ├── AbstractEntity.java          @MappedSuperclass: id + identity generation
│   └── AbstractAuditedEntity.java   @MappedSuperclass: createdAt/updatedAt + @PrePersist/@PreUpdate
├── category/             # one package per aggregate
│   ├── Category.java         entity
│   ├── CategoryRepository.java
│   ├── CategoryService.java
│   ├── CategoryController.java
│   ├── CategoryRequest.java   validated request record
│   └── CategoryResponse.java  response record
├── product/              # same six-part shape
├── permission/           # same six-part shape
├── role/                 # same six-part shape; owns role_permissions
├── user/                 # same shape, split request DTOs (create requires a password)
│   ├── User.java
│   ├── UserRepository.java
│   ├── UserService.java       BCrypt hashing happens here
│   ├── UserController.java
│   ├── UserCreateRequest.java
│   ├── UserUpdateRequest.java
│   └── UserResponse.java      no password field
└── security/
    ├── SecurityConfig.java             filter chain, URL → permission matrix, PasswordEncoder
    ├── DatabaseUserDetailsService.java loads a user by username for authentication
    └── SecurityUser.java               User ↔ Spring Security UserDetails adapter

src/main/resources/
├── application.yml       # base configuration, runnable with no profile
├── application-local.yml # 'local' profile: SQL logging + DEBUG for this package
└── data.sql              # development seed data, including the three accounts

src/test/java/com/example/datamodel/
├── DataModelApiApplicationTests.java    2  context smoke test + main() bootstrap
├── PostgresApiIntegrationTest.java      6  Testcontainers + PostgreSQL; auto-skipped with no runtime
├── category/CategoryServiceTest.java   11  Mockito unit tests, no Spring context
├── category/CategoryApiTest.java       11  MockMvc API tests
├── product/ProductServiceTest.java     14  Mockito unit tests, no Spring context
├── product/ProductApiTest.java         10  MockMvc API tests
├── product/ProductRepositoryTest.java   5  @DataJpaTest slice tests
├── permission/PermissionServiceTest.java 11 Mockito unit tests
├── permission/PermissionApiTest.java   12  MockMvc API tests
├── role/RoleServiceTest.java           13  Mockito unit tests
├── role/RoleApiTest.java               14  MockMvc API tests
├── user/UserServiceTest.java           13  Mockito unit tests, incl. hashing delegation
├── user/UserApiTest.java               18  MockMvc API tests, incl. hash-never-leaks
├── user/UserRepositoryTest.java         6  @DataJpaTest: timestamps + @EntityGraph
└── security/SecurityApiTest.java       12  401/403 matrix, HTTP Basic, authority derivation

src/test/resources/
└── application-test.yml  # 'test' profile: skips seed data
```

Each layer has one job: controllers translate HTTP, services own transactions and business rules,
repositories own queries, and records carry data across the boundary. Entities never leave the
service layer — they are mapped to response records inside the transaction, which is what makes
`spring.jpa.open-in-view=false` safe.

## Tests

158 tests in four tiers:

- **Service unit tests** (`CategoryServiceTest`, `ProductServiceTest`, `PermissionServiceTest`,
  `RoleServiceTest`, `UserServiceTest`) — plain Mockito, no Spring context, so they run in well
  under a second and pin down business rules: not-found and conflict paths, the category lookup
  being skipped when `categoryId` is unchanged, the flush that makes a foreign-key violation surface
  as a 409, that an unknown role or permission id leaves the entity untouched, that `UserService`
  delegates hashing to `PasswordEncoder` rather than doing it itself, and that omitting a password on
  update preserves the stored hash. Named `shouldExpectedBehavior_whenCondition`.
- **API tests** (`CategoryApiTest`, `ProductApiTest`, `PermissionApiTest`, `RoleApiTest`,
  `UserApiTest`) — `@SpringBootTest` + `@AutoConfigureMockMvc` + `@Transactional`, asserting real
  HTTP status codes, `Location` headers, `PagedModel` JSON shape and RFC 9457 error bodies. Each
  carries a class-level `@WithMockUser` granting only the authorities it needs, so the security
  filter chain stays **active** rather than being switched off. `UserApiTest` also asserts the
  response contains no password field and no BCrypt hash.
- **Repository slice tests** (`ProductRepositoryTest`, `UserRepositoryTest`) — `@DataJpaTest` against
  an embedded database, covering the derived queries, paging, the `@PrePersist`/`@PreUpdate`
  timestamp callbacks, and — via `Hibernate.isInitialized` — that the `@EntityGraph` declarations
  really do load roles and permissions eagerly instead of fanning out into N+1.
- **Security test** (`SecurityApiTest`) — the authentication and authorization matrix end to end
  through the real filter chain: 401 for missing, unknown, wrong-password and disabled credentials;
  403 for an authenticated caller without the permission; 200 with it; authority derivation and
  de-duplication across two roles sharing a permission.
- **Containerized integration test** (`PostgresApiIntegrationTest`) — runs the whole API against a
  real PostgreSQL started by Testcontainers (`@ServiceConnection`), proving the JPA mapping,
  identity generation and foreign-key behaviour hold on a production-class database rather than only
  on H2. That includes the generated DDL for both many-to-many join tables: one test round-trips
  `user → user_roles → role → role_permissions → permission` and then authenticates through it.
  Guarded by `@EnabledIf`, so it is **skipped, not failed**, when no container runtime is
  reachable — the build stays green either way.

Tests activate the `test` profile, which sets `spring.sql.init.mode=never` so each test starts from
an empty database and creates only the rows it asserts on.

The container tier needs a Docker-API socket. This machine has rootless **Podman**, not Docker, so
`pom.xml` points Testcontainers at it: the `testcontainers.dockerHost` property defaults to
`unix://${env.XDG_RUNTIME_DIR}/podman/podman.sock` and surefire exports it as `DOCKER_HOST`.
`podman.socket` must be active (`systemctl --user start podman.socket`). Override with
`-Dtestcontainers.dockerHost=unix:///path/to/socket`.

### Coverage

JaCoCo 0.8.16 measures coverage and **the build enforces 100%** on instruction, branch, line,
method and class counters:

```bash
./mvnw verify     # runs the tests, then fails if any counter is below 100%
./mvnw test       # runs the tests and writes the report without enforcing
```

The HTML report lands in `target/site/jacoco/index.html`. Current status: **100% on every counter,
zero missed** (1982 instructions, 52 branches, 412 lines, 175 methods, 35 classes). Nothing is
excluded — including `DataModelApiApplication.main`, which
`shouldBootstrapApplication_whenMainIsInvoked` exercises on an isolated in-memory database with no
web server so it cannot disturb the other test contexts.

Two JaCoCo behaviours make this gate easier to hold than it looks:

- **Record accessors and generated `equals`/`hashCode`/`toString` are filtered out.** Only the
  canonical constructor and methods you write yourself (such as a `from(entity)` factory) are
  counted. Adding a DTO record is therefore cheap; adding an entity getter is not, because every
  accessor on an `@Entity` class *is* counted and must be reached by a test.
- **Lambdas are counted as separate synthetic methods.** A `() -> notFound(id)` supplier is only
  covered if some test actually takes that branch, and a `stream().filter(x -> …)` predicate is only
  covered if the stream has at least one element. This is why the resolution loops in `RoleService`
  and `UserService` are plain `for` loops rather than streams: their branches are reachable and
  testable without conjuring a non-empty stream.

The gate does **not** depend on the container tier: the H2-backed tiers reach 100% on their own, so
`./mvnw clean verify` passes identically with the PostgreSQL tests running (158 run, 0 skipped) and
with them skipped for want of a runtime (152 run, 6 skipped) — same counters either way. Verified
both ways.

### Static analysis (SonarQube)

`sonar-maven-plugin` is wired into the build but **not bound to any phase**, so ordinary builds are
unaffected. Run it explicitly against a SonarQube server:

```bash
./mvnw clean verify sonar:sonar -Dsonar.token=$SONAR_TOKEN
```

`verify` must come first — the scanner reads `target/site/jacoco/jacoco.xml` for coverage and reports
0% without it. `sonar.host.url`, `sonar.projectKey`, `sonar.java.source` and the JaCoCo report path
are properties in `pom.xml`; **the token is deliberately not**, so pass it on the command line or via
the `SONAR_TOKEN` environment variable.

Last run against SonarQube Community Build 26.11:

| Metric | Result |
| ------ | ------ |
| Reliability / Security / Maintainability / Security-review ratings | **A / A / A / A** |
| Bugs, vulnerabilities, code smells, security hotspots | **0 / 0 / 0 / 0** |
| Coverage | 100.0% |
| Duplicated lines | 2.7% (threshold 3%) |
| Open issues | 0 |

**One finding is Accepted rather than fixed: `java:S4502`** ("make sure disabling CSRF is safe
here") on the `csrf(AbstractHttpConfigurer::disable)` call in `SecurityConfig`. CSRF defends ambient
authority — a session cookie a browser replays automatically on a forged cross-site request. This API
sets no cookie and keeps no session, and every request carries its own HTTP Basic credentials that a
cross-site request cannot supply, so there is nothing for a token to protect. The justification is
recorded as a comment above the call **and** on the SonarQube issue; revisit it if cookie- or
session-based authentication is ever introduced.

Two things were changed to reach this, both real improvements rather than metric-chasing:

- `DataModelApiApplicationTests` had a test that called `main()` and asserted nothing (`java:S2699`).
  It now asserts the bootstrap does not throw, and `contextLoads()` asserts the security filter chain
  was actually assembled.
- The five entities duplicated their `@Id` block and, for `Product` and `User`, an identical
  `@PrePersist`/`@PreUpdate` timestamp pair. Those moved to `AbstractEntity` and
  `AbstractAuditedEntity` in `com.example.datamodel.persistence`, cutting duplicated lines from 94 to
  54 (4.7% → 2.7%) and the total instruction count from 2007 to 1982. The timestamp callback was the
  one worth extracting on merit alone: both columns are `not null`, so an entity that half-copied it
  would fail on insert rather than degrade quietly.

> Note on the quality gate: SonarQube's default "Sonar way" gate scores **new code**, and on a
> project's first analysis there is no baseline, so every `new_*` condition reads 0 and the gate
> passes trivially. The table above is the *overall* codebase, which is the stricter reading — the
> project would also pass a gate configured to score the whole codebase.

## Notes

- `com.example.datamodel` is a placeholder base package from Spring Initializr. Rename it project-wide
  (and `groupId`/`artifactId` in `pom.xml`) before this becomes anything real.
- The schema is generated from annotations, which is fine for development but not for production
  migrations. Add Flyway or Liquibase before deploying anywhere with data you care about.
- Uniqueness of `Category.name`, `Product.sku`, `Permission.name`, `Role.name` and `User.username`
  is enforced twice: checked in the service to return a readable 409, and backed by a database
  unique constraint.
- **The permission names are written twice** — as string literals in `SecurityConfig` and as rows in
  `data.sql`. Nothing ties them together, so renaming a permission in one place and not the other
  silently locks everyone out of that endpoint. Extracting them into a shared constant or seeding
  them from code is the obvious next step.
- **Authentication is HTTP Basic only.** There is no session, no login endpoint, no logout, no
  token issuance or refresh. That is deliberate: it needs no extra dependency and is trivial to test.
  Swapping in JWT or form login means replacing the `httpBasic(...)` call in `SecurityConfig` and
  nothing else in the model.
- **`/h2-console/**` is `permitAll`.** Fine for a local dev database, not fine in any deployed
  environment — remove the exemption (and ideally the `spring-boot-h2console` dependency) first.
- **Nothing stops an administrator from deleting or disabling their own account**, or the last
  remaining `ADMIN`. A real deployment needs a guard on that.
- **`data.sql` is not covered by the test suite** — tests run with `spring.sql.init.mode=never`. The
  seed script was verified by starting the application and exercising each account over HTTP, but a
  future edit to it will not be caught by `./mvnw verify`.
- **SQLite was tried and rejected.** Hibernate's community `SQLiteDialect` emits a table-level
  `primary key (id)` instead of SQLite's inline `INTEGER PRIMARY KEY` rowid alias, so identity
  columns never auto-generate: inserts land with `NULL` ids and Hibernate reads those rows back as
  `null` entities. H2 has no such problem.
- The repository is on branch `master` with no remote configured.

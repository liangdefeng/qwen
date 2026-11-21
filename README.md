# data-model-api

A Java 25 / Spring Boot 4 service that defines JPA data models and exposes them over a REST API.
It ships with a small but complete example domain — `Category` (one) to `Product` (many) — that
demonstrates the full pattern end to end: entity, repository, service, DTO, controller, validation,
error handling and tests. Replace those two entities with your own to build out the real model.

## Stack

| Component        | Version            |
| ---------------- | ------------------ |
| Java             | 25 (built with `--release 25`) |
| Spring Boot      | 4.1.2              |
| Spring Framework | 7.0.10             |
| Spring Data JPA  | 4.1.2              |
| Hibernate        | 7.4.13.Final       |
| Jackson          | 3.1.7              |
| H2               | 2.4.240            |
| Tomcat (embedded)| 10.1.60            |
| JUnit Jupiter    | 6.0.3              |
| Maven            | 3.10.0 (via wrapper) |

No system-wide Maven or Java toolchain install is required beyond a JDK 25 — `./mvnw` downloads
Maven on first use.

## Build and run

```bash
./mvnw spring-boot:run                                        # run the API
./mvnw spring-boot:run -Dspring-boot.run.profiles=local       # run with SQL logging
./mvnw test                                                   # run the 58 tests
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
(`ddl-auto=create-drop`) and re-seeded from `src/main/resources/data.sql`, giving 3 categories and
7 products to work with immediately. Nothing survives a restart. To keep data between runs, point
`spring.datasource.url` at `jdbc:h2:file:./data/datamodel`; for a real database, change that URL and
add the matching driver dependency.

The H2 web console is enabled at `/h2-console` (JDBC URL `jdbc:h2:mem:datamodel`, user `sa`, empty
password).

## Data model

```
Category 1 ────< N Product
```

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

## API

All responses are JSON. List endpoints return a Spring Data `PagedModel`:

```json
{ "content": [ ... ], "page": { "size": 20, "number": 0, "totalElements": 7, "totalPages": 1 } }
```

Paging and sorting use the standard query parameters: `page` (0-based), `size`, `sort=property,asc|desc`.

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

Request bodies:

```json
// POST/PUT /api/categories
{ "name": "Hardware", "description": "Physical devices" }

// POST/PUT /api/products
{ "sku": "HW-0001", "name": "Mechanical Keyboard", "description": "Tenkeyless",
  "price": 89.99, "quantityInStock": 42, "categoryId": 1 }
```

Product responses flatten the category to `categoryId` and `categoryName` so clients need no second
round trip:

```json
{ "id": 1, "sku": "HW-0001", "name": "Mechanical Keyboard", "description": "Tenkeyless layout",
  "price": 89.99, "quantityInStock": 42, "categoryId": 1, "categoryName": "Hardware",
  "createdAt": "2026-11-14T15:15:11.127829Z", "updatedAt": "2026-11-14T15:15:11.127829Z" }
```

### Quick tour

```bash
B=http://localhost:8081

curl -s "$B/api/categories"
curl -s "$B/api/products?categoryId=1&size=5"
curl -s -X POST "$B/api/categories" -H 'Content-Type: application/json' \
     -d '{"name":"Furniture","description":"Desks and chairs"}'
curl -s -X DELETE "$B/api/categories/1"        # 409 while products reference it
```

### Errors

Every error is an RFC 9457 problem document, produced by `ApiExceptionHandler`:

| Status | Cause |
| ------ | ----- |
| 400 | Bean Validation failure — the body adds an `errors` object keyed by field |
| 404 | No row matches the id, or a referenced category does not exist |
| 409 | Duplicate `Category.name` or `Product.sku`, or a delete that violates the foreign key |

```json
{ "title": "Bad Request", "status": 400, "detail": "One or more request fields are invalid.",
  "instance": "/api/categories", "errors": { "name": "must not be blank" } }
```

## Project layout

```
src/main/java/com/example/datamodel/
├── DataModelApiApplication.java
├── api/                  # cross-cutting web concerns
│   ├── ApiExceptionHandler.java
│   ├── ConflictException.java
│   └── NotFoundException.java
├── category/             # one package per aggregate
│   ├── Category.java         entity
│   ├── CategoryRepository.java
│   ├── CategoryService.java
│   ├── CategoryController.java
│   ├── CategoryRequest.java   validated request record
│   └── CategoryResponse.java  response record
└── product/              # same six-part shape

src/main/resources/
├── application.yml       # base configuration, runnable with no profile
├── application-local.yml # 'local' profile: SQL logging + DEBUG for this package
└── data.sql              # development seed data

src/test/java/com/example/datamodel/
├── DataModelApiApplicationTests.java    2  context smoke test + main() bootstrap
├── PostgresApiIntegrationTest.java      5  Testcontainers + PostgreSQL; auto-skipped with no runtime
├── category/CategoryServiceTest.java   11  Mockito unit tests, no Spring context
├── category/CategoryApiTest.java       11  MockMvc API tests
├── product/ProductServiceTest.java     14  Mockito unit tests, no Spring context
├── product/ProductApiTest.java         10  MockMvc API tests
└── product/ProductRepositoryTest.java   5  @DataJpaTest slice tests

src/test/resources/
└── application-test.yml  # 'test' profile: skips seed data
```

Each layer has one job: controllers translate HTTP, services own transactions and business rules,
repositories own queries, and records carry data across the boundary. Entities never leave the
service layer — they are mapped to response records inside the transaction, which is what makes
`spring.jpa.open-in-view=false` safe.

## Tests

58 tests in four tiers:

- **Service unit tests** (`CategoryServiceTest`, `ProductServiceTest`) — plain Mockito, no Spring
  context, so they run in well under a second and pin down business rules: not-found and conflict
  paths, the category lookup being skipped when `categoryId` is unchanged, and the flush that makes
  a foreign-key violation surface as a 409. Named `shouldExpectedBehavior_whenCondition`.
- **API tests** (`CategoryApiTest`, `ProductApiTest`) — `@SpringBootTest` + `@AutoConfigureMockMvc`
  + `@Transactional`, asserting real HTTP status codes, `Location` headers, `PagedModel` JSON shape
  and RFC 9457 error bodies.
- **Repository slice test** (`ProductRepositoryTest`) — `@DataJpaTest` against an embedded database,
  covering the derived queries, paging, and the `@PrePersist`/`@PreUpdate` timestamp callbacks.
- **Containerized integration test** (`PostgresApiIntegrationTest`) — runs the whole API against a
  real PostgreSQL started by Testcontainers (`@ServiceConnection`), proving the JPA mapping,
  identity generation and foreign-key behaviour hold on a production-class database rather than only
  on H2. Guarded by `@EnabledIf`, so it is **skipped, not failed**, when no container runtime is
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
zero missed** (719 instructions, 16 branches, 157 lines, 76 methods, 14 classes). Nothing is
excluded — including `DataModelApiApplication.main`, which
`shouldBootstrapApplication_whenMainIsInvoked` exercises on an isolated in-memory database with no
web server so it cannot disturb the other test contexts.

The gate does **not** depend on the container tier: the H2-backed tiers reach 100% on their own, so
`./mvnw clean verify` passes identically with the PostgreSQL tests running (58 run, 0 skipped) and
with them skipped for want of a runtime (53 run, 5 skipped). Verified both ways.

## Notes

- `com.example.datamodel` is a placeholder base package from Spring Initializr. Rename it project-wide
  (and `groupId`/`artifactId` in `pom.xml`) before this becomes anything real.
- The schema is generated from annotations, which is fine for development but not for production
  migrations. Add Flyway or Liquibase before deploying anywhere with data you care about.
- Uniqueness of `Category.name` and `Product.sku` is enforced twice: checked in the service to
  return a readable 409, and backed by a database unique constraint.
- **SQLite was tried and rejected.** Hibernate's community `SQLiteDialect` emits a table-level
  `primary key (id)` instead of SQLite's inline `INTEGER PRIMARY KEY` rowid alias, so identity
  columns never auto-generate: inserts land with `NULL` ids and Hibernate reads those rows back as
  `null` entities. H2 has no such problem.
- The repository is on branch `master` with no remote configured.

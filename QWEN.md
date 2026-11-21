# QWEN.md

Context file for Qwen Code sessions working in `/home/liangdf/qwen`.

> Amended after scaffolding. Intent is preserved; anything describing a stack the code does not use
> has been corrected to match what is on disk and verified by `./mvnw test`. Where the code does
> **not** yet meet a guardrail below, that is called out rather than glossed over.

# Project Context & Tech Stack

- **Language:** Java 25 (LTS) — compiled with `--release 25` (OpenJDK 25.0.5 here, `JAVA_HOME` unset). Records and text blocks are used idiomatically. JPA entities must stay ordinary mutable classes with a no-arg constructor; they cannot be records.
- **Framework:** Spring Boot **4.1.2** (Spring Framework 7.0.10) with Spring Web MVC, Spring Data JPA 4.1.2, Hibernate 7.4.13.Final and Jakarta Bean Validation.
- **Database:** **H2 2.4.240, in-memory.** Schema generated from entity annotations (`ddl-auto=create-drop`), seeded from `data.sql`. See **Database decisions** below for what was tried and rejected.
- **Build Tool:** Maven via the wrapper — `./mvnw` bootstraps Maven 3.10.0 into `~/.m2/wrapper`. No system Maven, no Gradle.
- **JSON:** **Jackson 3.1.7** — `jackson-databind`/`jackson-core` are 3.x (`tools.jackson.*`); `jackson-annotations` is still 2.21 (`com.fasterxml.jackson.annotation`).
- **Concurrency:** virtual threads enabled (`spring.threads.virtual.enabled=true`).
- **Coverage:** JaCoCo 0.8.16, wired into the build and **enforced at 100%** on every counter by `./mvnw verify`.
- **Containers:** **Podman 5.4.2 is installed and works** — rootless (uid 1001), `crun` runtime, verified by running `docker.io/library/alpine`. There is still **no Docker**. Caveat: `podman.socket` is **inactive and disabled** and `DOCKER_HOST` is unset, so nothing speaking the Docker API (Testcontainers included) can connect until the socket is started. See **Testcontainers** under Testing Standards.

## Build & Test Commands

- **Compile & Package:** `./mvnw clean package -DskipTests`
- **Run All Tests:** `./mvnw test` — **53 tests, all passing**
- **Run Single Test Class:** `./mvnw test -Dtest=ProductApiTest`
- **Tests + coverage gate:** `./mvnw verify` — runs the tests, writes the JaCoCo report, and **fails the build unless every counter is at 100%**. This is the command to trust.
- **Start Application Locally:** `./mvnw spring-boot:run -Dspring-boot.run.profiles=local`
- Add `-B -ntp` for machine-readable output.
- **Port 8080 is permanently occupied** on this machine by an unrelated Tomcat service, so the app fails to start there. Use `-Dspring-boot.run.arguments=--server.port=8081`. Do not kill whatever holds 8080 — it is not part of this project.
- **Always run `clean` after deleting or renaming a file under `src/*/resources`.** Maven does not prune `target/`, so the stale copy stays on the classpath and keeps affecting builds. This caused a genuinely confusing failure here.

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

Two aggregates exist today — `category/` and `product/` — with `Category` (one) → `Product` (many).

**Dependency rule:** `product` depends on `category`, never the reverse. `Category` deliberately has
no `products` collection; adding one creates a package cycle.

## Coding Conventions & Guardrails

- **DTOs & Immutability:** DTOs are Java `record`s. JPA entities are never exposed by controllers — they are mapped to response records inside the service transaction. No `@ConfigurationProperties` class exists yet; use a record when adding one.
- **Dependency Injection:** constructor injection exclusively in main code. `@Autowired` fields appear only in tests, which is conventional there.
- **Concurrency:** virtual threads are on for the blocking JDBC workload; prefer them over manual thread pools. Verified — request threads are `tomcat-handler-N`, not `http-nio-<port>-exec-N`.
- **Validation:** payloads are validated at the controller boundary with `@Valid` plus Jakarta constraints on the request records. Entities carry only JPA constraints, not Bean Validation ones.
- **Database Migrations:** **guardrail not yet met.** The schema comes from annotations; there is no Flyway/Liquibase. Acceptable for the in-memory dev database, but versioned migrations must be added before any environment holding data that matters.
- **Error Handling:** every app-raised error returns a `ProblemDetail`. Note it implements **RFC 9457** (which obsoletes RFC 7807) — same class, newer spec number. `spring.mvc.problemdetails.enabled` is left at its default `false`, so framework-default errors (405, 500, …) still use Boot's standard `/error` body rather than a problem document. Nothing is swallowed silently.
- **Formatting:** Spring house style as generated by Initializr — **tabs** for indentation, `this.` prefix on instance field/method access, import order static → java → third-party → `org.springframework` → `com.example` → `jakarta`.

## Testing Standards

Three tiers, **53 tests, 100% coverage on every JaCoCo counter**:

- **Unit Tests:** JUnit + Mockito (`@ExtendWith(MockitoExtension.class)`, BDDMockito `given/willReturn/then`) for service-layer logic **without loading the Spring context** — `CategoryServiceTest` (11), `ProductServiceTest` (14).
- **API tests:** `@SpringBootTest` + `@AutoConfigureMockMvc` + `@Transactional` with MockMvc — `CategoryApiTest` (11), `ProductApiTest` (10).
- **Repository slice test:** `@DataJpaTest` — `ProductRepositoryTest` (5), covering the derived queries, paging, and the `@PrePersist`/`@PreUpdate` timestamp callbacks. Plus `DataModelApiApplicationTests` (2): a context smoke test and `shouldBootstrapApplication_whenMainIsInvoked`.
- **Naming:** `shouldExpectedBehavior_whenCondition` — applied to the Mockito unit tests. **The 27 API/repository/context tests still use descriptive names** (e.g. `createsCategoryAndReturns201WithLocation`); rename them when touching those files, or on request.
- Tests activate the `test` profile (`@ActiveProfiles("test")`) → `src/test/resources/application-test.yml`.

### Coverage is enforced at 100%

JaCoCo 0.8.16 (confirmed to instrument Java 25 class files) is bound into the build: `prepare-agent`,
`report` at `test`, and a `check` at `verify` demanding **1.00** of INSTRUCTION, BRANCH, LINE, METHOD
and CLASS at BUNDLE level. `./mvnw verify` prints `All coverage checks have been met`. The HTML
report lands in `target/site/jacoco/index.html`.

- **There are no exclusions.** Instead of excluding the bootstrap class, `shouldBootstrapApplication_whenMainIsInvoked` calls `main` with `--spring.main.web-application-type=none` and its own `jdbc:h2:mem:bootstrap-probe` database. That isolation matters — a second context running `create-drop` against the shared `datamodel` database would wipe the schema other test contexts are using.
- **Keep it at 100%:** new code ships with its test in the same change. `./mvnw verify` is the gate.
- Two gaps here were non-obvious and are worth remembering: `@PreUpdate` only fires if the test actually **flushes** the update (the `@Transactional` API tests roll back without flushing, so the callback never ran), and covering a controller's 404 path does **not** cover its happy path.

### Testcontainers

**Not used — but no longer blocked.** Podman 5.4.2 is installed and runs containers, so the old "no
container runtime" reason is gone. Two things are still needed before `@ServiceConnection` tests
would run:

```bash
systemctl --user start podman.socket     # add 'enable' to persist across logins
export DOCKER_HOST=unix:///run/user/1001/podman/podman.sock
```

Rootless Podman typically also needs `TESTCONTAINERS_RYUK_DISABLED=true`, because Ryuk binds a
privileged port and mounts the Docker socket. None of this is wired into the build, and adopting it
means first choosing a real database to containerize — see **Database decisions**.

### Test traps already paid for

- **Never create `src/test/resources/application.yml` (or `.properties`).** It *shadows* the main config instead of overriding it, silently dropping every main property from all tests. Profile-specific files load *in addition to* the main one — that is why `application-test.yml` exists. The only symptom is a stray `spring.jpa.open-in-view is enabled by default` warning.
- API tests share one persistence context with the code under test. To test a delete that should hit a foreign key, `entityManager.flush()` then `clear()` first — otherwise Hibernate's pre-flush transience check fires `TransientPropertyValueException` before the constraint does. After a request that fails at flush time, `clear()` again before querying, because the failed statement is still queued and auto-flush re-runs it.
- `jsonPath` parses numbers as `Integer` — compare ids with `id.intValue()`.
- `data.sql` bypasses `@PrePersist`, so it must set `created_at`/`updated_at` explicitly; both columns are `not null`.

## Spring Boot 4 gotchas (verified here — do not assume Boot 3 knowledge applies)

- **Starters were renamed.** `pom.xml` uses `spring-boot-starter-webmvc` (not `-web`), plus `spring-boot-starter-webmvc-test`, `spring-boot-starter-data-jpa-test`, `spring-boot-starter-validation-test` and `spring-boot-h2console`. **`spring-boot-starter-test` does not exist in Boot 4.**
- **Test annotations moved.** `@DataJpaTest` → `org.springframework.boot.data.jpa.test.autoconfigure`; `@AutoConfigureMockMvc`/`@WebMvcTest` → `org.springframework.boot.webmvc.test.autoconfigure`; `@AutoConfigureTestDatabase` → `org.springframework.boot.jdbc.test.autoconfigure`. Only `@SpringBootTest` kept its old package.
- **Config metadata is split across module jars.** `spring.jpa.*` lives in `spring-boot-jpa`/`spring-boot-hibernate`/`spring-boot`, `spring.mvc.*` in `spring-boot-webmvc` — not in `spring-boot-autoconfigure`. Grepping only the autoconfigure jar wrongly suggests a property was removed. To check one: `./mvnw dependency:build-classpath -Dmdep.outputFile=/tmp/cp.txt`, then scan `META-INF/spring-configuration-metadata.json` across every jar.
- **`spring.h2.console.*` kept its name** even though the starter became `spring-boot-h2console`.
- **`PagedModel` has no static `wrap()`** in Spring Data 4.1.2 — use `new PagedModel<>(page)`. It serializes as `{"content":[...],"page":{"size","number","totalElements","totalPages"}}`. Don't return a raw `Page` from a controller.
- **Spring Initializr emits a broken parent version.** It generates `<version>4.1.2.RELEASE</version>`, which 404s on Maven Central; the real artifact is `4.1.2`. Symptom: "Non-resolvable parent POM" on a brand-new skeleton.

## Database decisions

- **H2 in-memory** is the dev database: rebuilt from annotations and re-seeded from `data.sql` on every start, so nothing survives a restart. For persistence across runs use `jdbc:h2:file:./data/datamodel`.
- **SQLite was tried and rejected.** Hibernate's community `SQLiteDialect` emits a *table-level* `primary key (id)` instead of SQLite's inline `INTEGER PRIMARY KEY` rowid alias, so identity columns never auto-generate: inserts land with `NULL` ids and Hibernate reads those rows back as `null` entities. Symptoms were NPEs inside `Page.getContent()`, `404` instead of `204` on delete, and a missing `409`. Do not retry SQLite without addressing that.
- **PostgreSQL + Flyway/Liquibase is not implemented** — there is no PostgreSQL server installed locally. Podman 5.4.2 now makes a containerized PostgreSQL feasible (via Testcontainers, or plain `podman run -p 5432:5432 …`), but adopting it still means adding the driver, a `postgres` profile, and versioned migrations. H2 remains the dev default by explicit choice.
- **Uniqueness** of `Category.name` and `Product.sku` is enforced twice: a service pre-check returning a readable 409, plus a database unique constraint as backstop.
- `CategoryService.delete` calls `flush()` after `deleteById`. **This is load-bearing, not noise** — without it the foreign-key violation surfaces at commit time, after a 204 has already been written, and the client gets a 500 instead of a 409.
- `Product.category` is `LAZY`; `ProductRepository` declares `@EntityGraph(attributePaths = "category")` on its finders to avoid N+1 when building responses.

## Additional References

- @pom.xml
- @src/main/resources/application.yml
- @src/main/resources/application-local.yml
- @src/test/resources/application-test.yml
- @README.md — API reference, endpoint tables, error shapes, quick tour

## Guidance for future sessions

1. **No commits and no remote.** Everything is untracked on branch `master`. Ask before staging or committing; never push.
2. **`com.example.datamodel` and the `data-model-api` artifact id are Initializr placeholders.** Renaming touches every source file plus `pom.xml` — confirm first.
3. **Verify Boot 4 APIs empirically instead of recalling Boot 3.** Inspect the jars (`javap`, or `zipfile` over the dependency classpath) before relying on a class, annotation or property. Several plausible guesses were wrong.
4. **Absent, and not to be added unprompted:** Spring Security, Actuator, OpenAPI/Swagger, observability, migrations, and a Testcontainers tier. Podman is now available if one is ever wanted — ask first.
5. **Re-verify after changing the build.** `./mvnw clean verify` is the source of truth (it also enforces the 100% coverage gate) — don't report success without running it.

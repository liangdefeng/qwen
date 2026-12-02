# 9. Build and Deployment

## 9.1 Reactor

```
pom.xml                 packaging=pom; parent spring-boot-starter-parent 4.1.3
├── api/pom.xml         Spring Boot application — JPA, security, no Vaadin
└── ui/pom.xml          Spring Boot application — Vaadin Flow, no database
```

The root POM owns the module list, the shared plugin configuration, the Vaadin BOM import and the
properties both modules need. Neither child declares a version for a Boot-managed dependency.

Build tooling is the **Maven wrapper**: `./mvnw` bootstraps Maven 3.10.0 into `~/.m2/wrapper`. There
is no system Maven and no Gradle. `JAVA_HOME` is unset on this machine; the JDK on `PATH` is OpenJDK
25.0.5.1 and the compiler runs with `--release 25`.

## 9.2 Commands

```bash
./mvnw clean verify                            # THE gate: tests + 100% coverage, per module
./mvnw clean package -DskipTests               # api/target/api-*.jar and ui/target/ui-*.jar
./mvnw test                                    # tests and reports, no enforcement

./mvnw -pl api test                            # one module
./mvnw -pl api test -Dtest=ProductApiTest      # one class
./mvnw -pl ui clean verify                     # console only

# Run the API (8081 here — 8080 is taken, see 9.4)
./mvnw -pl api spring-boot:run -Dspring-boot.run.arguments=--server.port=8081
./mvnw -pl api spring-boot:run -Dspring-boot.run.profiles=local     # same, with SQL logging

# Run the console, pointed at wherever the API actually is
./mvnw -pl ui spring-boot:run \
    -Dspring-boot.run.arguments="--server.port=8082 --app.api.base-url=http://localhost:8081"

java -jar api/target/api-0.0.1-SNAPSHOT.jar --server.port=8081
java -jar ui/target/ui-0.0.1-SNAPSHOT.jar --server.port=8082 --app.api.base-url=http://localhost:8081
```

Add `-B -ntp` for machine-readable output. **`./mvnw clean verify` is the source of truth** — do not
report a change as working without running it.

## 9.3 Plugin configuration

| Plugin | Where | Binding | Purpose |
| --- | --- | --- | --- |
| `maven-surefire-plugin` | root | default | Exports `DOCKER_HOST=${testcontainers.dockerHost}` so the container tier finds rootless Podman. **Additive only** — `argLine` is left to JaCoCo. |
| `jacoco-maven-plugin` 0.8.16 | root | `prepare-agent`, `report`@`test`, `check`@`verify` | Measures coverage and fails the build below 1.00 on five counters at BUNDLE level |
| `sonar-maven-plugin` 5.9.0.7382 | root | **no phase** | Static analysis, run explicitly only, so ordinary builds are unaffected |
| `spring-boot-maven-plugin` | both children | default | Repackages each module into an executable jar |
| `vaadin-maven-plugin` 25.3.7 | `ui` | `prepare-frontend` only | Writes Vaadin's generated frontend scaffolding and build token. No `build-frontend`, so no Node/npm/Vite. |

`sonar-maven-plugin` reads `target/site/jacoco/jacoco.xml` for coverage and reports 0% without it, so
`verify` must come first:

```bash
./mvnw clean verify sonar:sonar -Dsonar.token=$SONAR_TOKEN
```

`sonar.host.url`, `sonar.projectKey`, `sonar.java.source` and the report path are POM properties.
**The token is deliberately not** — pass it on the command line or via `SONAR_TOKEN`. `.sonar/` is
gitignored.

## 9.4 Ports and startup order

| Application | Default port | Notes |
| --- | --- | --- |
| `api` | 8080 | **8080 is permanently occupied on the development machine** by an unrelated Tomcat service, so the API fails to start there. Use `--server.port=8081`. Do not kill whatever holds 8080 — it is not part of this project. |
| `ui` | 8081 | Set in `ui/src/main/resources/application.yml` so both can run at once. |
| H2 console | — | Served by the API at `/h2-console` (JDBC URL `jdbc:h2:mem:datamodel`, user `sa`, empty password) |

**Start `api` first.** The console has no user store and authenticates every login against
`GET /api/me`, so it cannot log anyone in while the API is down.

`app.api.base-url` does **not** follow `server.port`. If the API moves off 8080, the console needs a
matching `--app.api.base-url` or every call will hit the wrong service.

## 9.5 Configuration reference

### `api/src/main/resources/application.yml`

| Key | Value | Effect |
| --- | --- | --- |
| `spring.application.name` | `data-model-api` | |
| `spring.threads.virtual.enabled` | `true` | Request handling on virtual threads — suited to blocking JDBC |
| `spring.datasource.url` | `jdbc:h2:mem:datamodel;DB_CLOSE_DELAY=-1` | In-memory; rebuilt every start |
| `spring.datasource.username` / `password` | `sa` / `""` | |
| `spring.jpa.hibernate.ddl-auto` | `create-drop` | Schema from annotations |
| `spring.jpa.defer-datasource-initialization` | `true` | `data.sql` runs after the schema exists |
| `spring.jpa.open-in-view` | `false` | Mapping happens inside service transactions |
| `spring.h2.console.enabled` / `.path` | `true` / `/h2-console` | Dev browser into the database |

> **Stale block:** the file also carries an `app.api.*` section (`base-url`, `username`, `password`)
> with a comment about the Vaadin UI. **Nothing in the `api` module binds it** — there is no
> `@ConfigurationProperties(prefix = "app.api")` on that side. It is left over from before the module
> split and should be deleted. Recorded as [gap G-10](11-known-gaps-and-risks.md).

### `api/src/main/resources/application-local.yml`

Developer diagnostics only — `show-sql: true`, `format_sql: true`, `DEBUG` for
`com.example.datamodel`. The API is fully runnable with no profile at all.

### `api/src/test/resources/application-test.yml`

One key: `spring.sql.init.mode: never`. Tests start from an empty database.

### `ui/src/main/resources/application.yml`

| Key | Value | Effect |
| --- | --- | --- |
| `server.port` | `8081` | Leaves 8080 to the API |
| `spring.application.name` | `data-model-ui` | |
| `spring.threads.virtual.enabled` | `true` | Blocking HTTP calls on virtual threads |
| `app.api.base-url` | `http://localhost:8080` | Where the API is |
| `app.api.username` | `ui-service` | Shared service account (ADMIN) |
| `app.api.password` | `ui-service-password` | **Plaintext in a committed file** |

The `ui` module has no `application-test.yml` and no profiles.

## 9.6 Runtime prerequisites

| Requirement | Status on the development machine |
| --- | --- |
| JDK 25 | OpenJDK 25.0.5.1 (`JAVA_HOME` unset; resolved from `PATH`) |
| Maven | None needed — the wrapper downloads 3.10.0 on first use |
| Node / npm | **Not required.** No frontend build runs. |
| Container runtime (tests only) | Rootless **Podman 5.4.2**, `crun`, `podman.socket` active. No Docker. The Docker-API socket is enough for Testcontainers. |
| Network access | Only for the first `./mvnw` (Maven download) and any uncached dependency |

## 9.7 Deployment readiness

There is **no deployment automation**: no Dockerfile, no compose file, no Kubernetes manifest, no CI
pipeline, no release process. The jars are executable and that is the extent of it.

Before this can be deployed anywhere that matters, in rough order:

| # | Blocker | Section |
| --- | --- | --- |
| 1 | Rotate or remove the four seeded accounts — hashes *and* plaintext are committed in `data.sql` | [05-security-design](05-security-design.md#55-credential-and-secret-handling) |
| 2 | Externalise `app.api.password` (env var or secret store); it is plaintext in a committed YAML file | 9.5 |
| 3 | Remove `/h2-console/**` `permitAll` and drop the `spring-boot-h2console` dependency | [05-security-design](05-security-design.md#54-csrf-framing-and-the-h2-console) |
| 4 | Add versioned migrations (Flyway/Liquibase) and stop using `ddl-auto=create-drop` | [06-persistence-design](06-persistence-design.md#61-datasource-and-schema-lifecycle) |
| 5 | Put a real database behind a `postgres` profile; move the PostgreSQL driver to `runtime` scope | [06-persistence-design](06-persistence-design.md#67-database-portability) |
| 6 | Add health/readiness endpoints and basic observability — none exist | [11-known-gaps-and-risks](11-known-gaps-and-risks.md) |
| 7 | Guard against an administrator deleting or disabling their own account or the last `ADMIN` | [05-security-design](05-security-design.md#57-threat-considerations) |
| 8 | Terminate TLS; both apps listen on plain HTTP | 9.4 |
| 9 | Add paging to the console, or it will show 20 rows of any larger dataset | [07-ui-console-design](07-ui-console-design.md#two-limitations-worth-knowing) |
| 10 | Run both applications together at least once and verify a console login end to end | [08-testing-strategy](08-testing-strategy.md#88-what-the-suite-does-not-cover) |

## 9.8 Repository and workflow facts

- Branch `master`, one remote `origin` over **HTTPS**. Network git commands prompt for credentials and
  hang a non-interactive shell; probe with `GIT_TERMINAL_PROMPT=0`. Pushes are performed by the user,
  not by tooling.
- Commits follow Conventional Commits (`feat:`, `fix:`, `test:`, `docs:`, `build:`, `refactor:`) and
  are made only after `./mvnw clean verify` passes.
- `com.example.datamodel` and the `data-model-api` artifact id are **Spring Initializr placeholders**.
  Renaming touches every source file plus all three POMs — confirm before doing it.
- Spring Initializr emitted a broken parent version when this project was scaffolded
  (`4.1.2.RELEASE`, which 404s on Central; the real artifact was `4.1.2`). On a "Non-resolvable parent
  POM" for a brand-new skeleton, check for a stray `.RELEASE` suffix first.

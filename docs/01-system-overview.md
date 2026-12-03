# 1. System Overview

| | |
| --- | --- |
| **System** | `data-model-api` — JPA data models exposed over REST, plus a Vaadin Flow console that consumes them |
| **Status** | Implemented and building green; not production-ready (see [11-known-gaps-and-risks](11-known-gaps-and-risks.md)) |
| **Repository layout** | One Maven reactor, two independently deployable Spring Boot applications (`api`, `ui`) |
| **Audience for this document** | Engineers joining the project, reviewers, and anyone deciding whether to build on it |

## 1.1 Purpose

The system has two jobs that were designed to be separable:

1. **Define and expose a data model.** Entities, relationships and invariants are expressed once as JPA
   mappings and served over a JSON REST API with validation, consistent error bodies and role-based
   access control.
2. **Provide an administrative console.** A server-side Vaadin UI lets a human browse and edit the same
   data through the same API an external client would use — never through an in-process shortcut.

The domain currently modelled is deliberately small but complete: a **catalogue** aggregate
(`Category` one → `Product` many) and an **access-control** aggregate set (`User` ↔ `Role` ↔
`Permission`, plus `Group` ↔ `Role`). It exists to demonstrate the full pattern end to end — entity,
repository, service, DTO, controller, validation, error handling, security and tests — so that real
entities can be added by copying it.

## 1.2 System context

```mermaid
graph LR
    subgraph Clients
        H[Human operator<br/>browser]
        E[External API client<br/>curl / service]
    end

    subgraph "data-model-api reactor"
        UI["ui — Vaadin Flow console<br/>port 8081<br/>session-based form login"]
        API["api — REST service<br/>port 8080<br/>stateless HTTP Basic"]
        DB[("H2 in-memory<br/>jdbc:h2:mem:datamodel")]
    end

    H -->|HTTPS + session cookie| UI
    E -->|HTTP Basic| API
    UI -->|"GET /api/me — the operator's own credentials"| API
    UI -->|"CRUD — shared ui-service account"| API
    API -->|JDBC / Hibernate| DB
```

Two distinct identities cross the `ui → api` boundary, and that distinction is the single most
important thing to understand about the system:

| Caller | Credentials used | Purpose |
| --- | --- | --- |
| The operator logging in | Their own username and password | Verified once against `GET /api/me`; a 200 means the credentials are valid. The password is then dropped. |
| Every subsequent data call | The shared `ui-service` account (ADMIN) | The console holds no user password to send, and the API refuses its session cookie. |

**Consequence:** the API cannot distinguish one console user from another. Per-user access inside the
console is therefore enforced by `@RolesAllowed` on each view, which makes that annotation
load-bearing rather than decorative. See [05-security-design](05-security-design.md#56-console-access-control).

## 1.3 Actors

| Actor | Authenticates as | Can do |
| --- | --- | --- |
| Administrator | `admin` (role `ADMIN`) | Everything, including user, role, permission and group administration |
| Catalogue editor | `editor` (role `CATALOGUE_EDITOR`) | Read and write categories and products |
| Reader | `viewer` (role `READER`) | Read categories and products only |
| Console service account | `ui-service` (role `ADMIN`) | Not a person — the identity all console data traffic carries |
| External service | any of the above, or a newly provisioned account | Whatever its roles' permissions allow |

All four accounts are seeded by `api/src/main/resources/data.sql` with **committed BCrypt hashes of
committed plaintext passwords**. They are development fixtures and must be rotated or removed before
the configuration reaches anywhere that matters.

## 1.4 Scope

**In scope**

- CRUD over eight aggregates plus `GET /api/me`, all under `/api/**`.
- Authentication (HTTP Basic, BCrypt against the `users` table) and authorization (permission names
  derived from roles, matched per URL).
- A Vaadin console with one working model screen (Categories) and a reusable CRUD screen pattern.
- An automated test suite with a build-enforced 100% coverage gate and a PostgreSQL container tier.

**Explicitly out of scope** — not present, and not to be added unprompted:

- Actuator, health/readiness probes, metrics, tracing, structured logging.
- OpenAPI/Swagger generation.
- Versioned schema migrations (Flyway/Liquibase). The schema is generated from annotations.
- Token-based auth (JWT/OAuth2), login/logout endpoints, password reset, account self-service.
- Container images, compose files, Kubernetes manifests, CI pipelines.
- Five of the six console screens: only Categories exists.

## 1.5 Quality attributes and how the design meets them

| Attribute | Target | How it is achieved | Where to read more |
| --- | --- | --- | --- |
| **Correctness** | No untested code path | JaCoCo gate at 1.00 on instruction, branch, line, method and class counters, applied **per module** with zero exclusions | [08-testing-strategy](08-testing-strategy.md#84-the-100-coverage-gate) |
| **Consistency** | One shape per aggregate | Feature-per-aggregate packages with an identical six-part structure; a shared `ApiExceptionHandler` renders every app-raised error as an RFC 9457 problem document | [02-architecture](02-architecture.md#24-the-aggregate-package-shape) |
| **Security** | Least privilege per endpoint | URL→permission matrix in one class; BCrypt hashing confined to `UserService`; no password field in any response record | [05-security-design](05-security-design.md) |
| **Portability** | Not H2-specific | A Testcontainers tier runs the whole API against `postgres:18-alpine`, exercising the generated DDL for all three join tables | [06-persistence-design](06-persistence-design.md#67-database-portability) |
| **Performance** | No N+1 on hot paths | Every association is `LAZY`; every finder that maps to a response carries an `@EntityGraph`, including the per-request `findByUsername` lookup | [06-persistence-design](06-persistence-design.md#64-fetch-strategy-and-n1-avoidance) |
| **Throughput headroom** | Blocking I/O without thread-pool exhaustion | Virtual threads enabled in both modules (`spring.threads.virtual.enabled=true`), suited to blocking JDBC and blocking HTTP | [09-build-and-deployment](09-build-and-deployment.md#95-configuration-reference) |
| **Modularity** | Console must not drag in persistence | Separate Maven modules that share **no** code; `ui` does not depend on the `api` jar, so Hibernate and the entities never reach its classpath | [02-architecture](02-architecture.md#22-the-two-module-split) |
| **Testability** | UI covered without a browser | Karibu Testing drives views headlessly; `MockRestServiceServer` asserts what actually goes over the wire | [08-testing-strategy](08-testing-strategy.md#83-the-ui-tiers) |
| **Simplicity** | No premature abstraction | No shared kernel, no generic base controller/service, no mapping framework. Duplication is accepted where an abstraction would obscure more than it saves | [10-architecture-decisions](10-architecture-decisions.md) |

## 1.6 Technology baseline

Versions below were read from the effective build, not from documentation.

| Concern | Choice | Version |
| --- | --- | --- |
| Language | Java (records, text blocks, virtual threads) | 25 — OpenJDK 25.0.5.1, compiled with `--release 25` |
| Application framework | Spring Boot | 4.1.3 |
| Core container | Spring Framework | 7.0.11 |
| Security | Spring Security | 7.1.3 |
| Persistence | Spring Data JPA / Hibernate ORM | 4.1.3 / 7.4.15.Final |
| Web | Spring Web MVC on embedded Tomcat | via `spring-boot-starter-webmvc` |
| JSON | Jackson | `tools.jackson.*` 3.1.8; `jackson-annotations` still 2.x |
| Validation | Jakarta Bean Validation | via `spring-boot-starter-validation` |
| Dev database | H2, in-memory | 2.4.240 |
| Test database | PostgreSQL via Testcontainers | `postgres:18-alpine`, Testcontainers 2.0.5, driver 42.7.14 |
| UI framework | Vaadin Flow (server-side Java) | platform 25.3.7, Flow 25.3.x |
| UI testing | Karibu Testing | 2.8.0 |
| Unit/API testing | JUnit Jupiter, Mockito, AssertJ, MockMvc | JUnit 6.0.3 |
| Coverage | JaCoCo | 0.8.16 |
| Static analysis | SonarQube (`sonar-maven-plugin`, unbound) | 5.9.0.7382 |
| Build | Maven via wrapper (`./mvnw`) | 3.10.0 |
| Container runtime (tests) | Rootless Podman | 5.4.2 |

**Boot 4 is not Boot 3.** Several names changed: the web starter is `spring-boot-starter-webmvc`
(there is no `spring-boot-starter-test`; it split into `-webmvc-test`, `-data-jpa-test`,
`-validation-test`, `-security-test`), test annotations moved packages
(`@AutoConfigureMockMvc` → `org.springframework.boot.webmvc.test.autoconfigure`,
`@DataJpaTest` → `org.springframework.boot.data.jpa.test.autoconfigure`), and
`spring-boot-h2console` registers **no** `SecurityFilterChain` of its own. APIs are verified against
the jars rather than recalled — see [10-architecture-decisions](10-architecture-decisions.md) for how
that habit shaped the design.

## 1.7 Design constraints that shaped everything else

1. **The 100% coverage gate is a design input, not an afterthought.** It rules out lambdas where a
   method reference will do, rules out `ComponentRenderer` row actions that only run in a real
   browser, and rules out utility classes with private constructors. These constraints are recorded
   where they bite rather than treated as style preferences.
2. **No frontend toolchain.** Vaadin serves its precompiled bundle; the build triggers no Node, npm or
   Vite step. Anything requiring authored JavaScript is out of scope by construction.
3. **Dependencies point one way.** `product → category`, `user → role → permission`, `security → user`.
   No inverse collections, because an inverse collection is a package cycle.
4. **Entities never cross the HTTP boundary.** Every response is a record mapped inside the service
   transaction, which is what makes `spring.jpa.open-in-view=false` safe.
5. **Local environment quirks are treated as facts.** Port 8080 is permanently occupied by an
   unrelated Tomcat on the development machine; the container runtime is rootless Podman, not Docker.
   Both are handled in configuration rather than worked around by hand.

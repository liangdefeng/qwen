# QWEN.md

Context file for Qwen Code sessions working in `/home/liangdf/qwen`.

# Project Context & Tech Stack

- **Language:** Java 25 (LTS) — use modern Java features idiomatically (Records, Pattern Matching, Sealed Classes, Text Blocks, and Virtual Threads).
- **Framework:** Spring Boot (latest stable) with Spring Web, Spring Data JPA, and Bean Validation.
- **Build Tool:** Maven (`./mvnw`) — *change to `./gradlew` if using Gradle*.

## Build & Test Commands

- **Compile & Package:** `./mvnw clean package -DskipTests`
- **Run All Tests:** `./mvnw test`
- **Run Single Test Class:** `./mvnw test -Dtest=ClassNameTest`
- **Start Application Locally:** `./mvnw spring-boot:run -Dspring-boot.run.profiles=local`

## Architecture & Package Structure

Follow a strict layered/feature architecture under `com.example.project`:
- `controller/` — REST endpoints only. Keep thin; delegate business logic to services.
- `service/` — Business logic and transaction boundaries (`@Transactional`).
- `repository/` — Spring Data JPA interfaces.
- `domain/` (or `model/`) — JPA entities and domain value objects.
- `dto/` — Immutable Java `record` types for API requests and responses.
- `exception/` — Custom domain exceptions and a centralized `@RestControllerAdvice` handler using RFC 7807 `ProblemDetail`.

## Coding Conventions & Guardrails

- **DTOs & Immutability:** Always use Java `record`s for DTOs, configuration properties (`@ConfigurationProperties`), and internal value objects. Never expose JPA entities directly in REST controllers.
- **Dependency Injection:** Use constructor injection exclusively. Avoid field injection (`@Autowired` on fields).
- **Concurrency:** Prefer Virtual Threads (`spring.threads.virtual.enabled=true`) over manual thread pools for blocking I/O tasks.
- **Validation:** Validate incoming payloads at the controller boundary using Jakarta Validation (`@Valid`, `@NotNull`, `@NotBlank`).
- **Database Migrations:** Never rely on `ddl-auto=update` in production. Generate a versioned SQL migration file for every schema change.
- **Error Handling:** Return standard Spring `ProblemDetail` payloads for all 4xx/5xx API errors. Do not swallow exceptions silently.

## Testing Standards

- **Unit Tests:** Use JUnit 5 and Mockito for service-layer logic without loading the Spring context.
- **Integration Tests:** Use `@SpringBootTest` with Testcontainers (`@ServiceConnection`) for repository and full API endpoint verification.
- **Naming:** Follow `shouldExpectedBehavior_whenCondition` for test method names.

## Additional References

- @pom.xml
- @src/main/resources/application.yml


## Guidance for future sessions

1. **Re-analyze before advising.** This file is a snapshot of an empty directory and goes stale the moment anything is added. Re-run discovery (`ls`, manifest read, `README` read) rather than trusting the "nothing exists" claims above.
2. **Establish the stack with the user, not by assumption.** If asked to build something here, confirm language, framework, and package manager first; nothing in the repo constrains those choices.
3. **Update this file as the project grows.** Replace the `TODO` command lines with verified commands, and record real conventions once code exists to demonstrate them. Keep entries factual and sourced from files actually read.
4. **First commit is still pending.** `QWEN.md` is currently untracked. Ask before staging or committing anything — no commit history exists to match style against, and the user has not authorized a commit.
5. **No remote is configured.** Do not attempt `git push`, and do not assume an upstream or forge (GitHub/GitLab) integration exists.

# Design Documents

Design documentation for **`data-model-api`** — a Java 25 / Spring Boot 4 system that defines JPA data
models, exposes them over a REST API with role-based access control, and ships a Vaadin Flow
administrative console that consumes that API as an external client would.

These documents describe **why the system is shaped the way it is**. For how to build and run it, see
the repository [`README.md`](../README.md). For the accumulated operational knowledge and verified
facts a coding agent needs, see [`QWEN.md`](../QWEN.md).

## Reading order

| # | Document | Read it to answer |
| --- | --- | --- |
| 1 | [System Overview](01-system-overview.md) | What is this system, who uses it, what is in and out of scope, and what does it run on? |
| 2 | [Architecture](02-architecture.md) | How is it decomposed, why are there two applications that share no code, and what rules keep the package graph clean? |
| 3 | [Domain Model](03-domain-model.md) | What are the entities, tables, relationships and invariants — and what does the model deliberately *not* do? |
| 4 | [API Contract](04-api-contract.md) | What exactly does each endpoint accept and return, and what does an error look like? |
| 5 | [Security Design](05-security-design.md) | How does a caller prove who they are, how is a permission decided, and what is knowingly unsafe? |
| 6 | [Persistence Design](06-persistence-design.md) | How is the schema produced, how is N+1 avoided, and why does a delete call `flush()`? |
| 7 | [Console Design](07-ui-console-design.md) | How does the Vaadin UI work, how does it log in, and how do you add a screen? |
| 8 | [Testing Strategy](08-testing-strategy.md) | What is tested at which tier, how is 100% coverage enforced, and what traps have already been paid for? |
| 9 | [Build and Deployment](09-build-and-deployment.md) | What are the commands, ports, configuration keys and prerequisites — and what blocks deployment? |
| 10 | [Architecture Decisions](10-architecture-decisions.md) | Why was each significant choice made, and what was rejected? 22 ADRs with alternatives. |
| 11 | [Known Gaps and Risks](11-known-gaps-and-risks.md) | What is broken, missing or unsafe right now, in what order should it be fixed, and what only *looks* like a gap? |

**If you only read three:** [Architecture](02-architecture.md) for the shape,
[Architecture Decisions](10-architecture-decisions.md) for the reasoning, and
[Known Gaps](11-known-gaps-and-risks.md) for what not to trust.

**If you are about to change code:** read [Known Gaps](11-known-gaps-and-risks.md) §11.3 *Non-gaps*
first. Several things that look like defects are deliberate, and "fixing" them breaks the build or the
security model.

## Document map

```mermaid
graph TD
    O[01 Overview] --> A[02 Architecture]
    A --> D[03 Domain Model]
    A --> U[07 Console]
    D --> P[06 Persistence]
    D --> C[04 API Contract]
    C --> S[05 Security]
    U --> S
    P --> S
    A --> B[09 Build & Deployment]
    D --> T[08 Testing]
    C --> T
    U --> T
    B --> T
    S --> R[10 Decisions]
    P --> R
    U --> R
    T --> R
    R --> G[11 Gaps & Risks]
    S --> G
```

## Verification basis

Every factual claim in these documents was read out of the source tree at
`.qwen/worktrees/designer` (branch `worktree-designer`, commit `726ead5`) or measured from a build run
on **2026-12-02**:

```
./mvnw -B -ntp clean verify  →  BUILD SUCCESS
  api: Tests run: 195, Failures: 0, Errors: 0, Skipped: 0   (PostgreSQL container tier ran)
       All coverage checks have been met.
  ui : Tests run: 27,  Failures: 0, Errors: 0, Skipped: 0
       All coverage checks have been met.
```

Coverage counters were read from each module's `target/site/jacoco/jacoco.xml`. Dependency versions
were read from the local Maven repository, not from prose. Two claims about the framework were checked
against the jars with `javap`: that Boot 4.1.3's `H2ConsoleAutoConfiguration` declares no
`SecurityFilterChain`, and that Vaadin Flow 25.3.x ships only `AnonymousAllowed` in
`com.vaadin.flow.server.auth` while `AccessAnnotationChecker` reads the
`jakarta.annotation.security` annotations.

**Where these documents contradict `README.md` or `QWEN.md`, these documents are the more recent
reading** — and the discrepancy is itself recorded, in
[Known Gaps](11-known-gaps-and-risks.md#g-8-search-exists-on-categories-and-customers-only) (only
categories and customers accept `?search=`; the rest silently ignore it) and
[G-10](11-known-gaps-and-risks.md#g-10-dead-configuration-and-stale-comments-from-the-split) (stale
text left behind by the module split). The `README.md` claim that `GET /api/groups` accepted
`?search=` was **corrected on 2026-12-03** rather than left standing as a contradiction.

## Keeping these documents true

| Change to the code | Update |
| --- | --- |
| A new aggregate | [03](03-domain-model.md) tables and diagram · [04](04-api-contract.md) endpoint and schema tables · [05](05-security-design.md) permission matrix · [02](02-architecture.md) diagram if the dependency graph moved |
| A new endpoint or query parameter | [04](04-api-contract.md) · [05](05-security-design.md) if a rule was added |
| A change to `SecurityConfig` or the seed data | [05](05-security-design.md) · [03](03-domain-model.md#39-seed-data) · check [G-17](11-known-gaps-and-risks.md#g-17-permission-names-are-written-twice) |
| A new console screen | [07](07-ui-console-design.md) · [G-12](11-known-gaps-and-risks.md#g-12-five-model-screens-are-unwritten) |
| A new dependency, plugin, port or property | [01](01-system-overview.md#16-technology-baseline) · [09](09-build-and-deployment.md) |
| Any test added or removed | [08](08-testing-strategy.md) counts — re-run `./mvnw clean verify` and read the totals rather than adjusting the numbers by hand |
| Any gap closed | Delete its row and section from [11](11-known-gaps-and-risks.md); do not mark it done and leave it |

A verified fact that changes should be updated in the same commit as the change, and the superseded
claim deleted rather than left alongside the new one. `QWEN.md` is a self-modifying file in this
project and needs explicit approval to edit; these documents do not.

## Conventions used here

- File paths are relative to the repository root unless absolute.
- Class names are given unqualified where the package is obvious from context, fully qualified where
  it is not.
- 🔴 blocks deployment · 🟠 fix soon · 🟡 worth doing · ⚪ noted, low impact.
- Cross-references link to a section, not just a file, so a reader lands on the relevant paragraph.

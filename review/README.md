# Project review — `data-model-api`

**Reviewer:** project manager pass over the whole tree
**Date:** 2026-12-02
**Commit reviewed:** `726ead5` (*build: bump Spring Boot to 4.1.3, Vaadin to 25.3.7 and Karibu to 2.8.0*), branch `worktree-manager`, clean worktree
**Scope:** both modules, the build, the tests, the seed data, and the documentation

Every claim below was verified against the code or against a **running application**, not inferred.
The verification method is stated with each finding. Raw evidence is in [`evidence.md`](evidence.md).

---

## Verdict

The engineering here is **well above average**. Two independently deployable Spring Boot 4
applications, 222 tests, and a 100% coverage gate that actually passes — I ran it:

```
[INFO] Tests run: 195, Failures: 0, Errors: 0, Skipped: 0     (api)
[INFO] Tests run:  27, Failures: 0, Errors: 0, Skipped: 0     (ui)
[INFO] BUILD SUCCESS
```

The code is small, consistent, and unusually well-commented *about intent* rather than mechanics.
The documentation is honest about its own gaps, which is rare and valuable.

**But there is one blocking defect and a systematic documentation-drift problem.**

The headline: **the console cannot be deployed.** `java -jar ui/target/ui-0.0.1-SNAPSHOT.jar` — a
command the README documents as supported — fails at startup. The build is green because nothing in
the suite boots a real servlet container from the packaged artifact. That is the single most
important thing in this review.

The second theme is that `README.md` and `QWEN.md` have drifted from the code in **eight** places,
including two that flatly contradict each other. Given that `QWEN.md` is the durable context for
every future session, stale claims there are not cosmetic — they actively mislead.

---

## Findings by severity

| # | Severity | Finding | File |
|---|----------|---------|------|
| F1 | **P0 — blocking** | Packaged UI jar fails to start: `'vaadin-dev-server' not found`; no production-mode build exists | [01](01-p0-packaging.md) |
| F2 | P1 | README documents a `?search=` filter on `/api/groups` that does not exist | [02](02-p1-documentation-drift.md) |
| F3 | P1 | Both docs say 403 returns an empty body; it actually returns Boot's default error JSON | [02](02-p1-documentation-drift.md) |
| F4 | P1 | `QWEN.proposed.md` is tracked and fully superseded — every one of its headline claims is now false | [02](02-p1-documentation-drift.md) |
| F5 | P1 | `QWEN.md` test-tier counts are stale; three test classes are missing from the lists entirely | [02](02-p1-documentation-drift.md) |
| F6 | P1 | `QWEN.md`: "No `@ConfigurationProperties` class exists yet" — one does | [02](02-p1-documentation-drift.md) |
| F7 | P1 | Docs say Vaadin 25.3.7; the resolved Flow runtime is 25.3.9 | [02](02-p1-documentation-drift.md) |
| F8 | P1 | The "never yet run together" caveat is now closable — I ran them together and login works | [02](02-p1-documentation-drift.md) |
| F9 | P2 | `CrudView`: clicking **Edit** with no row selected opens a **create** dialog | [03](03-p2-code-defects.md) |
| F10 | P2 | `ApiCallException` javadoc contradicts `ApiClient`; users are shown raw JSON | [03](03-p2-code-defects.md) |
| F11 | P2 | Dead `app.api.*` config block left in the **api** module by the module split | [03](03-p2-code-defects.md) |
| F12 | P2 | Undocumented `FACTOR_PASSWORD` authority leaks via `/api/me` into console sessions | [03](03-p2-code-defects.md) |
| F13 | P2 | Error responses come in **three** shapes, not the two the docs describe | [03](03-p2-code-defects.md) |
| F14 | P3 | Every `verify` wastes 30s: Testcontainers reaps PostgreSQL before Hikari closes | [04](04-build-and-hygiene.md) |
| F15 | P3 | The console's default ports cannot work on this machine | [04](04-build-and-hygiene.md) |
| F16 | P3 | `data/` is not gitignored, though both docs recommend an H2 file DB there | [04](04-build-and-hygiene.md) |
| F17 | P3 | `.qwen-session` is excluded locally only, not via `.gitignore` | [04](04-build-and-hygiene.md) |

---

## What is genuinely good

Recorded in [05-strengths.md](05-strengths.md) so it does not get flattened by the findings above.
Highlights: the coverage gate is real and the documented numbers match exactly; the seed data had
never been verified end-to-end and I verified it — it is correct; and one open risk
(`@RolesAllowed("ADMIN")` vs a `ROLE_ADMIN` authority) turned out to **work**, which I traced
through the Vaadin and Spring Security bytecode to confirm rather than assume.

---

## Reading order

1. [01-p0-packaging.md](01-p0-packaging.md) — the blocker, with root cause and two fix options
2. [06-action-plan.md](06-action-plan.md) — the prioritised backlog, if you only read one file
3. [02](02-p1-documentation-drift.md) / [03](03-p2-code-defects.md) / [04](04-build-and-hygiene.md) — detail
4. [05-strengths.md](05-strengths.md) — what to keep doing
5. [evidence.md](evidence.md) — raw command output behind every claim

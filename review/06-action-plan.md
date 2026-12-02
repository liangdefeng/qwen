# Recommended action plan

Ordered by value per unit of effort. Nothing here has been applied — this is a proposal.

Note that several items touch `QWEN.md`, which is a self-modification and needs your explicit
approval. Those are marked **[approval]**.

---

## Do first

### 1. Make the console deployable — [F1](01-p0-packaging.md)

The only P0. Two sub-steps:

- **a.** Add a `production` profile to `ui/pom.xml` binding `build-frontend` with
  `<productionMode>true</productionMode>`. Verify locally whether it needs a Node toolchain before
  documenting it — `QWEN.md` currently states no Node build runs, and this would change that.
- **b.** Add a smoke test that boots a **real servlet container** in the `ui` module:
  `@SpringBootTest(webEnvironment = RANDOM_PORT)`. This is what was missing; all 27 existing tests
  are headless Karibu tests that cannot see a packaging failure. `UiSecurityConfig.filterChain`
  already carries the `@ConditionalOnWebApplication` guard such a test needs.

Do (b) even if (a) is deferred. Without it, the same class of failure can recur invisibly.

### 2. Delete `QWEN.proposed.md` — [F4](02-p1-documentation-drift.md#f4--qwenproposedmd-is-tracked-superseded-and-actively-misleading)

```bash
git rm QWEN.proposed.md
```

One command, removes eleven now-false claims from the repository, including "no Docker or Podman
here", "Testcontainers cannot be used", and "no commits and no remote". Its proposed amendment is
already live in `QWEN.md`. Highest value-per-effort item in this review.

### 3. Fix the Edit-with-no-selection bug — [F9](03-p2-code-defects.md#f9--clicking-edit-with-no-row-selected-opens-a-create-dialog)

A four-line guard in `CrudView`, mirroring the delete guard that is already there. It affects every
view built on `CrudView`, so fixing it now is much cheaper than after the other five views exist.
Add the matching Karibu test in the same change, or the coverage gate will fail on the new branch.

---

## Do next

### 4. Correct the `?search=` claim on `/api/groups` — [F2](02-p1-documentation-drift.md#f2--readme-claims-a-search-filter-on-apigroups-that-does-not-exist)

Cheapest correct action is to delete `; optional ?search=` from `README.md:295`. Better action is to
implement it: `Search.likePattern` exists, `CategoryRepository` is the template, and four more list
endpoints want the same thing. Whichever you choose, `README.md` and `QWEN.md` must stop
contradicting each other.

### 5. Make error bodies consistent — [F3](02-p1-documentation-drift.md#f3--both-docs-say-403-returns-an-empty-body-it-does-not) / [F13](03-p2-code-defects.md#f13--error-responses-come-in-three-shapes-not-two)

- Set `spring.mvc.problemdetails.enabled: true` → collapses malformed-JSON 400, unmapped 404 and 405
  into problem documents. Changes response bodies, so update the tests that assert them.
- Add the custom `AuthenticationEntryPoint` and `AccessDeniedHandler` that `QWEN.md` already names
  as a deliberate follow-up → closes 401 and 403 too.

Then the claim "every error this API raises is an RFC 9457 problem document" becomes true rather
than true-with-exceptions, and [F10](#6-parse-the-problem-document-in-the-console) gets much easier.

### 6. Parse the problem document in the console — [F10](03-p2-code-defects.md#f10--apicallexceptions-javadoc-contradicts-apiclient-and-users-see-raw-json)

Extract `detail` in `ApiClient`'s status handler instead of passing the raw body through. That makes
`ApiCallException`'s existing javadoc true, and stops notification popups showing raw JSON.
While there, catch `ResourceAccessException` in `ApiAuthenticationProvider` so an unreachable API
produces a readable login failure instead of an internal error — that is the most likely operator
mistake in this system, and both docs warn about it.

### 7. Delete the dead `app.api.*` block from the api module — [F11](03-p2-code-defects.md#f11--dead-appapi-configuration-in-the-api-module)

Leftover from the module split. Removes a second copy of the service password and a trap for the
next reader. Update the `data.sql:88` comment that points at it.

### 8. Decide on `FACTOR_PASSWORD` — [F12](03-p2-code-defects.md#f12--undocumented-factor_password-authority-leaks-into-apime-and-console-sessions)

Minimum viable: document it in both files, since `SecurityApiTest` already pins the behaviour and the
docs currently describe an authority set that does not exist. Better: filter it out of `MeController`,
which is a "what may I do?" endpoint and should not return a framework factor marker.

---

## Do when convenient

### 9. Refresh the `QWEN.md` counts **[approval]** — [F5](02-p1-documentation-drift.md#f5--qwenmd-test-tier-counts-are-stale) / [F6](02-p1-documentation-drift.md#f6--no-configurationproperties-class-exists-yet) / [F7](02-p1-documentation-drift.md#f7--vaadin-version-drift) / [F8](02-p1-documentation-drift.md#f8--the-never-yet-run-together-caveat-can-be-retired)

Fix the six wrong per-class counts, add the three missing test classes, correct "Unit Tests (62)" →
80 and "API tests (65)" → 81, correct the naming counts (80 `should*_when*` in api, 115 descriptive,
10 in ui), retract "No `@ConfigurationProperties` class exists yet", say "Vaadin platform 25.3.7
(Flow 25.3.9)", and replace the "never yet run together" caveat with the verified result.

**Recommendation:** drop the per-class numbers permanently and keep only the totals. They have
drifted twice now — `aa759ce` was itself a "correct two stale counts" commit — and they are the
least informative part of the section. If the breakdown is wanted, generate it from
`target/surefire-reports` rather than typing it.

### 10. Reclaim 30 seconds per build — [F14](04-build-and-hygiene.md#f14--every-mvnw-verify-wastes-30-seconds-on-a-shutdown-race)

Make the PostgreSQL container a singleton with its own JVM shutdown hook, or add
`@DirtiesContext(classMode = AFTER_CLASS)` to `PostgresApiIntegrationTest`, so the container outlives
the Spring context that holds its Hikari pool.

### 11. Repository hygiene — [F15](04-build-and-hygiene.md#f15--the-consoles-default-configuration-cannot-work-on-this-machine) / [F16](04-build-and-hygiene.md#f16--data-is-not-gitignored) / [F17](04-build-and-hygiene.md#f17--qwen-session-is-excluded-locally-only)

- Add `/data/` to `.gitignore` before anyone follows the documented H2-file-DB advice.
- Move `.qwen-session` from `.git/info/exclude` into `.gitignore`.
- Give the `ui` module defaults that work here (or a `local` profile mirroring `api`'s).

---

## Explicitly *not* recommended

**Do not chase the duplication metric.** Sonar reports 2.7% against a 3% threshold, and the recorded
analysis is that it is entirely JPA entity boilerplate — the controllers and services that share a
shape do not trip the 100-token CPD threshold. Inventing an abstraction for the six similar
aggregates would be churn, and would fight the feature-per-aggregate structure that is currently the
project's clearest strength.

**Do not re-enable CSRF to clear S4502.** The finding is accepted with sound reasoning that holds for
a stateless HTTP Basic API. Re-enabling it breaks every non-browser client and all 222 tests. It only
becomes correct to revisit if cookie- or session-based authentication is introduced — at which point
the `ui` module's session-based chain is the thing to look at, not the API's.

**Do not treat the clean Sonar scan as a security clearance.** Community Build performs no taint
analysis, so zero reported vulnerabilities says nothing about injection or traversal. The manual
review of untrusted-input handling still has to happen; it just has not been contradicted here.

---

## Known risks that are documented and correctly left open

These are recorded in the project's own docs, and I confirmed each is still accurate. They are not
findings — they are decisions with a deferred cost, and the deferral is reasonable for a
local-development project. Listed so they are not lost:

| Risk | Why it is acceptable now | What changes the answer |
|---|---|---|
| `Group` has no effect on authorization | It was asked for as a role-bundling model only | If groups are meant to grant access, add `User ↔ Group` and fold group-derived roles into `SecurityUser` |
| Permission names live in `SecurityConfig` **and** `data.sql` | Verified currently in step — all 12 seeded, all 12 matched | Any rename. Failure mode is silent lockout of one endpoint, invisible to the test suite. Highest-value latent refactor |
| `/h2-console/**` is `permitAll` | Local dev database | Any deployment whatsoever |
| BCrypt hashes and their plaintext are committed | Dev-only seed accounts | Any environment that matters |
| Nothing stops deleting/disabling the last `ADMIN` | Single-developer project | Any multi-admin deployment |
| No Flyway/Liquibase | Schema is `create-drop` on in-memory H2 | Any database holding data that matters |
| `@RolesAllowed` **denial** unverified at runtime | Allow path now confirmed working (see [05](05-strengths.md)) | Should be closed with a Karibu test using `MockVaadin.login(...)` and a READER-only principal |
| Five model screens unwritten | `CrudView` carries the shared machinery | Product, User, Role, Permission, Group views; fix [F9](03-p2-code-defects.md#f9--clicking-edit-with-no-row-selected-opens-a-create-dialog) **first** so the bug is not copied five times |

That last row is the sequencing argument for item 3: `CrudView` is the template for five views that
do not exist yet. Fixing the Edit bug after they are written means fixing it six times.

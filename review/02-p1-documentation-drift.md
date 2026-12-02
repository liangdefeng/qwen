# P1 — Documentation drift

Eight findings. `QWEN.md` is the durable context for every future session and `README.md` is the
entry point for every new reader, so wrong statements in them cost more than wrong statements
anywhere else.

**Important caveat:** editing `QWEN.md` is a self-modification and needs your explicit approval.
Everything in this file is a *recommendation*; nothing here has been applied.

---

## F2 — README claims a `?search=` filter on `/api/groups` that does not exist

`README.md:295`:

```
| GET    | `/api/groups`     | 200     | paged, sorted by `name` by default; optional `?search=` |
```

`QWEN.md:263` says the opposite — and is correct:

> their list endpoints still need the `?search=` parameter that `CategoryRepository.search` has.

**Verified against the running API** (admin credentials, seeded data):

```
GET /api/categories?search=soft  →  total = 1   ['Software']        ← filters, correct
GET /api/groups?search=AUDIT     →  total = 3   ['AUDITORS','CATALOGUE_TEAM','SUPERVISORS']
GET /api/groups                  →  total = 3   ['AUDITORS','CATALOGUE_TEAM','SUPERVISORS']
```

The parameter is **silently ignored**. The code agrees: `GroupController.findAll` takes only a
`Pageable`, `GroupService.findAll(Pageable)` has no search argument, and `GroupRepository` declares
no `search` query — unlike `CategoryRepository`.

**Why this is worse than a typo:** an unsupported query parameter that is accepted and ignored gives
the caller a false sense that filtering happened. A client filtering groups by name would receive the
full list and believe it had received a match.

**Fix:** either delete `; optional ?search=` from the README row, or implement it. Implementing is
the better answer — `Search.likePattern` already exists as a shared helper, `CategoryRepository`
is the template, and four more list endpoints want the same thing. Either way, the two documents
must stop contradicting each other.

---

## F3 — Both docs say 403 returns an empty body. It does not.

`QWEN.md`:

> **401 and 403 do not return `ProblemDetail`** … Empty body; 401 carries `WWW-Authenticate: Basic`.

`README.md` repeats this. **Verified live:**

```
GET /api/categories  (no credentials)
  → 401, content-length: 0, WWW-Authenticate: Basic realm="Realm", charset="UTF-8"   ✓ matches docs

POST /api/categories  (viewer, lacks category:write)
  → 403, body: {"timestamp":"2026-12-02T14:04:24.691Z","status":403,
                "error":"Forbidden","path":"/api/categories"}                        ✗ NOT empty
```

So 401 is empty as documented; **403 carries Boot's default error JSON.** The asymmetry has a real
cause: the Basic `AuthenticationEntryPoint` writes a bare `sendError` with no body, while the
`AccessDeniedHandler` forwards to Boot's `/error` dispatcher, which renders its standard body.

This matters to clients. Anyone writing an error parser against the documented behaviour will handle
two shapes and hit a third in production. See [F13](03-p2-code-defects.md) for the full picture and
the recommended fix.

---

## F4 — `QWEN.proposed.md` is tracked, superseded, and actively misleading

This file is committed to the repository. Its header says *"Not active … Review it, then replace
`QWEN.md` with everything below the line."* That replacement **already happened** — the live
`QWEN.md` opens with *"Amended after scaffolding"* and carries the newer content.

The proposal was never deleted, and every one of its headline claims is now false:

| `QWEN.proposed.md` says | Reality at `726ead5` |
|---|---|
| Spring Boot **4.1.2**, Spring Framework 7.0.10, Hibernate 7.4.13 | **4.1.3** / 7.0.11 / 7.4.15 |
| Jackson **3.1.7** | **3.1.8** |
| "**48 tests**, all passing" | **222** (195 api + 27 ui) |
| "`./mvnw test` — 48 tests" is the source of truth | `./mvnw clean verify`, which also gates coverage |
| "**no Docker** on this machine" | **Podman 5.4.2**, rootless, socket active |
| "Integration Tests with Testcontainers are **not used and cannot be**" | `PostgresApiIntegrationTest`, **6 tests, passing** |
| "**No commits and no remote.** Everything is untracked" | 15 commits, `origin/master` configured |
| "**Absent, and not to be added unprompted:** Spring Security, … Docker/Testcontainers" | Spring Security 7.1.3 **and** Testcontainers are both present and load-bearing |
| `@src/main/resources/application.yml`, `@README.md` | now `api/src/main/resources/…` after the module split |
| "Two aggregates exist today — `category/` and `product/`" | **six** aggregates |
| Coverage not mentioned | enforced at **100%** on five counters, per module |

**The risk is concrete, not theoretical.** A future session told to "check QWEN.proposed.md" — or
one that greps for Testcontainers and finds *"cannot be"* — would draw exactly the wrong conclusion,
and the file's authoritative tone ("verified by `./mvnw test`") makes it look trustworthy.

**Fix:** `git rm QWEN.proposed.md`. It has served its purpose; the amendment it proposed is live.
If the history is worth keeping, it is already in the commit that added it.

---

## F5 — `QWEN.md` test-tier counts are stale

The **totals are right** and the **coverage figures are exactly right** — I verified both:

```
api:  INSTRUCTION 2337/2337   BRANCH 60/60   LINE 486/486   METHOD 206/206   CLASS 44/44
ui :  INSTRUCTION  873/873    BRANCH 10/10   LINE 161/161   METHOD  51/51    CLASS 18/18
```

Those match `QWEN.md` to the digit. The per-class breakdown, however, does not:

| Class | `QWEN.md` says | Actual |
|---|---|---|
| `CategoryServiceTest` | 11 | **13** |
| `CategoryApiTest` | 11 | **13** |
| `SecurityApiTest` | 12 | **15** |
| `GroupServiceTest` | *not listed* | **12** |
| `GroupApiTest` | *not listed* | **14** |
| `RoleResolverTest` | *not listed* | **4** |

The tier subtotals follow: "Unit Tests (62)" is really **80**; "API tests (65)" is really **81**.
The `group` aggregate and `RoleResolver` are missing from the Testing Standards section entirely,
even though `README.md` does list them — so the two documents disagree again.

The naming claim is also off. `QWEN.md` says 69 methods use `shouldExpectedBehavior_whenCondition`
and "the other 89" use descriptive names; 69 + 89 = 158, but there are 195 api tests. Actual:

- **80** `should*_when*` methods in `api`, **10** in `ui`
- **115** descriptive names in `api` (195 − 80)

**Fix:** re-derive the counts from the build rather than by hand. This is the second time they have
drifted (`aa759ce` was itself a "correct two stale counts" commit), so consider dropping the
per-class numbers altogether and keeping only the totals, which are far less brittle — or
generating them from `target/surefire-reports`.

---

## F6 — "No `@ConfigurationProperties` class exists yet"

`QWEN.md:117`:

> No `@ConfigurationProperties` class exists yet; use a record when adding one.

`ui/src/main/java/com/example/datamodel/ui/api/ApiProperties.java` is exactly that:

```java
@ConfigurationProperties(prefix = "app.api")
public record ApiProperties(String baseUrl, String username, String password) {
```

bound via `@ConfigurationPropertiesScan` on `UiApplication`, and asserted in `UiApplicationTests`.
The advice ("use a record") was followed; the claim that none exists was not updated when it was.

---

## F7 — Vaadin version drift

The poms declare `<vaadin.version>25.3.7</vaadin.version>` and both docs say "Vaadin Flow 25.3.7".
The resolved runtime is:

```
com.vaadin:flow-server:jar:25.3.9:compile
com.vaadin:vaadin-spring:jar:25.3.9:compile
```

The component jars (`vaadin-grid-flow`, `vaadin-dialog-flow`, …) are 25.3.7; the **Flow core** is
25.3.9. This is normal — the platform BOM pins Flow separately from the component set — but "Vaadin
Flow 25.3.7" is not accurate, and it is the Flow version that matters for anything touching
navigation, access control or the servlet initialiser (which is precisely where [F1](01-p0-packaging.md) lives).

**Fix:** say "Vaadin platform 25.3.7 (Flow 25.3.9)".

---

## F8 — The "never yet run together" caveat can be retired

`QWEN.md`:

> **Never yet run together.** Each module is green in isolation, but the two applications have not
> been started side by side, so the console logging in against a live API is untested.

**I ran them together.** API on 8081, console on 8083 via `spring-boot:run`, then:

```
POST /login  username=admin   password=admin-password   → 302  Location: /            ✓
POST /login  username=viewer  password=viewer-password  → 302  Location: /            ✓
POST /login  username=admin   password=wrong-password   → 302  Location: /login?error ✓
GET  /categories  (anonymous)                           → 302  Location: /login       ✓
```

The split works: the console authenticates a human against the API's `/api/me`, rejects bad
credentials, and redirects anonymous callers to the login view. This caveat should be replaced with
the verified result — and note it is *only* `spring-boot:run` that works; see
[F1](01-p0-packaging.md) for why the jar does not.

**What is still unverified,** and should stay flagged: that `@RolesAllowed` actually *denies* a
READER. I checked whether curl can observe it — the `admin` and `viewer` sessions both get
`200` with a 7968-byte body for `/categories`, differing only in a session token. So the existing
caveat is accurate on that point, and closing it still needs a Karibu test using
`MockVaadin.login(...)` with a READER-only principal.

Separately, I confirmed the **allow** path works, which was an implicit risk: `@RolesAllowed("ADMIN")`
matches the `ROLE_ADMIN` authority the console receives. Traced through the bytecode —
`NavigationAccessControl.getRolesChecker` returns `VaadinRequest::isUserInRole`, and Spring
Security's `SecurityContextHolderAwareRequestWrapper.isGranted` prepends the `ROLE_` prefix when the
supplied role does not already carry it. Worth writing down, since the two halves of the system use
different conventions (`ADMIN` in the annotation, `ROLE_ADMIN` in the authority set) and nothing in
the code makes the bridge visible.

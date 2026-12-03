# 11. Known Gaps and Risks

Everything below is a **real, current** property of the code, found by reading it — not a hypothetical.
Each entry says what is true, why it matters, and what fixing it would involve.

**Severity:** 🔴 blocks deployment · 🟠 should be fixed soon · 🟡 worth doing · ⚪ noted, low impact

## 11.1 Register

| ID | Severity | Gap | Area |
| --- | --- | --- | --- |
| [G-1](#g-1-no-versioned-migrations) | 🔴 | No versioned migrations; schema is generated and dropped | Persistence |
| [G-2](#g-2-groups-grant-nothing) | 🟠 | `Group` has no path to any user, so it affects no authorization | Domain model |
| [G-3](#g-3-committed-credentials) | 🔴 | Four seeded accounts with committed hashes *and* plaintext; service password in YAML | Security |
| [G-4](#g-4-h2-console-is-permitall) | 🔴 | `/h2-console/**` is `permitAll` | Security |
| [G-5](#g-5-console-view-authorization-is-unverified) | 🟠 | `@RolesAllowed` denial is never observed at runtime | Console / testing |
| [G-6](#g-6-401-and-403-return-empty-bodies) | 🟡 | 401/403 are not problem documents | API contract |
| [G-7](#g-7-no-guard-against-administrative-self-lockout) | 🟠 | An admin can delete or disable their own account, or the last `ADMIN` | Security |
| [G-8](#g-8-search-exists-on-categories-and-customers-only) | 🟠 | Only `/api/categories` and `/api/customers` support `?search=`; the rest silently ignore it | API contract / docs |
| [G-9](#g-9-apicallexception-carries-the-raw-body) | 🟡 | The console shows raw JSON, not the problem document's `detail` | Console |
| [G-10](#g-10-dead-configuration-and-stale-comments-from-the-split) | 🟡 | Dead `app.api.*` block in the api module; stale comments in three places | Hygiene |
| [G-11](#g-11-the-console-has-no-paging) | 🟠 | The console can never show more than the API's default first page | Console |
| [G-12](#g-12-five-model-screens-are-unwritten) | 🟡 | Only Categories exists in the console | Console |
| [G-13](#g-13-the-two-applications-have-never-run-together) | 🟠 | No test or manual run has exercised a console login against a live API | Testing |
| [G-14](#g-14-datasql-is-untested) | 🟠 | A broken seed script passes `./mvnw clean verify` green | Testing |
| [G-15](#g-15-no-optimistic-locking) | 🟡 | Concurrent writes are last-write-wins | Persistence |
| [G-16](#g-16-no-observability) | 🟡 | No actuator, health checks, metrics, tracing or OpenAPI | Operations |
| [G-17](#g-17-permission-names-are-written-twice) | 🟠 | `SecurityConfig` literals and `data.sql` rows are not tied together | Security |
| [G-18](#g-18-placeholder-names) | ⚪ | `com.example.datamodel` and `data-model-api` are Initializr placeholders | Hygiene |
| [G-19](#g-19-no-tls-no-rate-limiting-no-request-ceiling) | 🔴 | Plain HTTP, no throttling, no page-size ceiling | Security / operations |
| [G-20](#g-20-search-wildcards-are-not-escaped) | ⚪ | `%` and `_` in a search term act as wildcards | API contract |
| [G-21](#g-21-unused-import) | ⚪ | One unused import in the console | Hygiene |

---

### G-1 No versioned migrations

`ddl-auto=create-drop` rebuilds the schema from annotations on every start; there is no Flyway or
Liquibase. Fine for an in-memory dev database. **Any environment holding data that matters cannot be
deployed this way** — there is no migration history, no rollback and no way to evolve a populated
schema.

*Fix:* add Flyway, generate a baseline migration from the current DDL, switch `ddl-auto` to `validate`,
and move seeding out of `data.sql` into a versioned migration.

### G-2 Groups grant nothing

`Group` bundles roles, but **nothing links a user to a group**, and `SecurityUser.from(user)` walks
only `user.getRoles()`. Joining a role to a group therefore changes what no user may do. This matches
what was asked for, but a reader of the schema will reasonably assume otherwise.

*Fix:* add a `User` ↔ `Group` association with its join table, and fold group-derived roles into the
authority walk in `SecurityUser`. That changes authority derivation, so `SecurityApiTest` must be
extended in the same change.

### G-3 Committed credentials

`api/src/main/resources/data.sql` seeds `admin/admin-password`, `editor/editor-password`,
`viewer/viewer-password` and `ui-service/ui-service-password` as committed BCrypt hashes, with the
plaintext written in the comments. `ui/src/main/resources/application.yml` holds
`app.api.password: ui-service-password` in plaintext.

*Fix:* rotate or delete the seeded accounts; move `app.api.password` to an environment variable or
secret store; keep a clearly-labelled fixture file for local development that is not the deployed
configuration.

### G-4 `/h2-console` is `permitAll`

Required because Boot 4.1.3's `H2ConsoleAutoConfiguration` registers no `SecurityFilterChain` of its
own (verified with `javap`). It exposes an unauthenticated SQL console over whatever port the API
listens on, and it needs CSRF disabled and `frameOptions(SAME_ORIGIN)` to function.

*Fix:* remove the `permitAll` matcher, the `frameOptions` relaxation and the `spring-boot-h2console`
dependency before deploying; keep them behind a `local`-only configuration if the console is still
wanted for development.

### G-5 Console view authorization is unverified

`@RolesAllowed("ADMIN")` on `CategoryView` is load-bearing — it is the only thing distinguishing one
console user from another, since all data calls go out as `ui-service`. But the denial has never been
observed. Vaadin serves the same bootstrap HTML to every authenticated caller and applies navigation
access control during the UIDL round-trip, so `curl` cannot see it.

*Fix:* a Karibu test that logs in a READER-only principal with `MockVaadin.login(...)` and asserts
navigation to `categories` is refused. Until then, treat the annotation as unproven.

### G-6 401 and 403 return empty bodies

They are produced by the security filter chain before the `DispatcherServlet`, so `ApiExceptionHandler`
never sees them. Every other app-raised error is an RFC 9457 problem document; these two are not, and
a client cannot tell "no credentials" from "insufficient permission" except by the status code and the
`WWW-Authenticate` header.

*Fix:* a custom `AuthenticationEntryPoint` and `AccessDeniedHandler` registered on the chain. Deliberate
follow-up, not something to half-add.

### G-7 No guard against administrative self-lockout

Nothing stops an administrator from deleting or disabling their own account, or the last remaining
`ADMIN`. With HTTP Basic and no recovery path, that ends all administrative access.

*Fix:* refuse a delete/disable that would remove the caller's own account or the last enabled `ADMIN`,
as a `409` from `UserService`.

### G-8 `search` exists on categories and customers only

`CategoryController.findAll` and `CustomerController.findAll` accept `?search=`; `ProductController`
accepts `?categoryId=` and `OrderController` accepts `?customerId=`; **roles, permissions, groups and
users accept no filter at all** and silently ignore one.

This matters more than it looks: `ApiClient.findAll` already sends `search` when the field has text,
so a future Products or Roles screen built on `CrudView` would appear to filter and would not.

*Fix:* copy `CategoryRepository.search` and the controller/service parameter to each list endpoint.
Add a test asserting a non-matching term returns an empty page, because the silent-ignore failure
mode is invisible otherwise.

> The `README.md` claim that `GET /api/groups` supported `?search=` — the reason this gap was
> originally filed — was **corrected rather than implemented** on 2026-12-03. The gap itself stands.

### G-9 `ApiCallException` carries the raw body

The constructor receives `new String(response.getBody().readAllBytes(), UTF_8)` — the **entire** problem
document, not its `detail`. The class javadoc says the message "carries the problem document's
`detail` where there is one"; it does not. `CrudView` then shows that string in a `Notification`, so a
validation failure displays as JSON.

*Fix:* parse the body into `ApiPage`-style record (or reuse the API's problem-document shape) and take
`detail`, falling back to the raw body when it is not JSON. Then correct the javadoc.

### G-10 Dead configuration and stale comments from the split

Three artefacts of the pre-split single application survive:

1. `api/src/main/resources/application.yml` still carries an `app.api.*` block (`base-url`,
   `username`, `password`) plus a comment about "the Vaadin UI". **Nothing in the `api` module binds
   it** — there is no `@ConfigurationProperties(prefix = "app.api")` on that side. It is dead config
   that also leaks the service-account password into a second file.
2. `ui/api/ApiProperties`' javadoc opens "The UI and the API are the same application but two separate
   security chains". They are no longer the same application.
3. `api/src/main/resources/data.sql`'s comment about `ui-service` points at "app.api.* in
   application.yml" — the file where that block no longer belongs.

*Fix:* delete the block from the api module's YAML and reword the two comments. None of this changes
behaviour, which is exactly why it has survived.

### G-11 The console has no paging

`ApiClient.findAll` sends no `page` or `size` parameter and discards `ApiPage.Meta`, returning only
`content`. The API's `@PageableDefault(size = 20)` therefore caps every console grid at 20 rows, with
no way to reach the rest and no indication that more exist.

*Fix:* thread `page`/`size` through `ApiClient.findAll`, keep the `Meta`, and put Vaadin's paging
controls on `CrudView`. This is a `CrudView` change, so it lands once and applies to every future
screen — worth doing before G-12 multiplies the number of screens.

### G-12 Five model screens are unwritten

Only `CategoryView` exists. Product, User, Role, Permission and Group screens do not. `CrudView` was
built to make these cheap, but each needs its `ui/dto` records, and the role/permission/group forms
need multi-select controls that `CategoryView` does not exercise.

*Fix:* follow [07-ui-console-design §7.6](07-ui-console-design.md#76-adding-a-new-screen), and add the
`?search=` parameters first (G-8) so the search field is not decorative.

### G-13 The two applications have never run together

Each module is green in isolation, but no test and no recorded manual run has booted `api` and `ui`
side by side. The console's login path — `LoginView` → `ApiAuthenticationProvider` → `GET /api/me` —
is entirely unexercised end to end.

*Fix:* start both (`api` first) and log in as each of the three human accounts, then automate it as a
smoke test or a documented manual check. Do this before trusting the module split.

### G-14 `data.sql` is untested

The `test` profile sets `spring.sql.init.mode=never`, so the seed script never runs during
`./mvnw clean verify`. A syntax error, a wrong join or a missing `created_at` passes the build green.
It was verified once by starting the application and exercising each account over `curl`.

*Fix:* one `@SpringBootTest` that runs **without** the `never` override (its own profile or an
explicit property) and asserts the seeded counts — 3 categories, 7 products, 9 product SKUs,
3 customers, 3 orders carrying 5 lines between them, 16 permissions, 3 roles, 3 groups, 4 users —
plus that `admin` can authenticate.

### G-15 No optimistic locking

No `@Version` column on any entity. Two concurrent `PUT`s to the same resource are last-write-wins,
and a stale console form silently overwrites a newer one.

*Fix:* add `@Version` to `AbstractEntity`, map the version through the response records and the
console's DTOs, and return `409` on `ObjectOptimisticLockingFailureException`. That touches every
wire record, so it is cheaper to do before the console has six screens than after.

### G-16 No observability

No Actuator, no health or readiness endpoints, no metrics, no tracing, no structured logging, no
OpenAPI description. A deployment cannot be probed by an orchestrator and the API cannot be browsed or
used to generate a client.

*Fix:* `spring-boot-starter-actuator` with health and info exposed, plus an OpenAPI starter compatible
with Boot 4 (springdoc or equivalent — verify against the Boot 4.1.x BOM before choosing one) if a
browsable contract is wanted. Both are absent **by choice** so far — they were explicitly not to be
added unprompted.

### G-17 Permission names are written twice

The authority strings are literals in `SecurityConfig` and rows in `data.sql`, with nothing tying them
together. Renaming one without the other silently locks everyone out of that endpoint — and because
`data.sql` is untested (G-14), the build would stay green.

*Fix:* a shared constants holder (e.g. `Permissions.PRODUCT_WRITE`) used by `SecurityConfig`, with a
test asserting every constant exists as a seeded row. That test also partly closes G-14.

### G-18 Placeholder names

`com.example.datamodel` and the `data-model-api` artifact id are Spring Initializr defaults. Renaming
touches every source file, both test trees and all three POMs.

*Fix:* do it once, deliberately, with `./mvnw clean verify` afterwards — and note that QWEN.md, README
and this `docs/` tree all quote the package name and would need the same pass.

### G-19 No TLS, no rate limiting, no request ceiling

Both applications listen on plain HTTP. There is no rate limiting on authentication, so password
guessing is unthrottled, and no ceiling on `?size=`, so a client can ask for a million rows.

*Fix:* terminate TLS at a proxy or enable it in Boot; add a page-size cap by constraining the
`Pageable` (Boot's `spring.data.web.pageable.max-page-size`); put authentication rate limiting in
front of the API.

### G-20 Search wildcards are not escaped

`Search.likePattern` lower-cases and wraps a term in `%` but does not escape `%` or `_` inside it, so a
user typing `%` searches for everything. A correctness quirk, not a security one — the term is bound as
a parameter.

*Fix:* escape `%`, `_` and the escape character, and add `escape` to the `LIKE` clause.

### G-21 Unused import

`ui/src/main/java/com/example/datamodel/ui/dto/CategoryResponse.java` imports `java.util.List` but the
record has no `List` component. Harmless; SonarQube did not flag it at the last scan.

*Fix:* delete the line.

## 11.2 Suggested order

1. **G-13, G-5** — prove the console actually works and actually denies. Both are cheap and both
   validate load-bearing assumptions the rest of the design rests on.
2. **G-11, G-15, G-9** — `CrudView` and the wire records change shape here. Do them before G-12
   multiplies the screens that would have to be updated.
3. **G-8, G-12** — add the missing `?search=` parameters, then the five missing screens.
4. **G-1, G-3, G-4, G-19** — the deployment blockers.
5. **G-14, G-17, G-2** — close the seed-script and permission-name loops, then decide whether groups
   should grant access at all.
6. **G-6, G-16, G-7** — polish and hardening.
7. **G-10, G-18, G-20, G-21** — hygiene, best done as one sweep.

## 11.3 Non-gaps

Recorded so they are not "fixed" by someone who has not read the reasoning:

| Looks like a gap | Is not |
| --- | --- |
| CSRF disabled on the API | Deliberate and justified — see [ADR-020](10-architecture-decisions.md#adr-020-accept-sonarqube-s4502-rather-than-re-enable-csrf). SonarQube finding `java:S4502` is Accepted with the reasoning on the issue. Revisit only if cookie- or session-based auth is introduced. |
| Duplicated DTO records between modules | The price of not putting Hibernate on the console's classpath — see [ADR-002](10-architecture-decisions.md#adr-002-two-deployable-applications-that-share-no-code). |
| Controllers and services that look alike | They do not trip SonarQube's 100-token CPD threshold. Inventing a base class for them would be churn; the duplication that was measured (entity boilerplate) has already been extracted. |
| `for` loops where a stream would be shorter | Deliberate: a stream predicate is a synthetic method the coverage gate cannot reach without conjuring a non-empty stream. See [ADR-016](10-architecture-decisions.md#adr-016-100-coverage-gate-with-no-exclusions). |
| `Search` as an interface | A utility class would get a private constructor that JaCoCo counts as uncoverable. |
| Method references instead of lambdas in views | Karibu cannot reach a lambda the way a browser would. See [ADR-015](10-architecture-decisions.md#adr-015-browserless-ui-testing-with-karibu). |

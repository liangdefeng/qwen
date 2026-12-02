# What is good, and should be kept

A review that only lists defects is not useful. These are the things that are working, several of
which I verified rather than took on trust — recorded so they are not damaged by the fixes in the
other files.

---

## The coverage gate is real, and the documented numbers are exact

`./mvnw clean verify` → `BUILD SUCCESS`, with all five counters at 100% **in each module
separately**:

```
api:  INSTRUCTION 2337/2337   BRANCH 60/60   LINE 486/486   COMPLEXITY 236/236   METHOD 206/206   CLASS 44/44
ui :  INSTRUCTION  873/873    BRANCH 10/10   LINE 161/161   COMPLEXITY  56/56    METHOD  51/51    CLASS 18/18
```

`QWEN.md` claims 2337/60/44 for `api` and 873/10/18 for `ui`. **They match to the digit.** In a
project whose documentation has drifted in eight other places, the fact that the hardest numbers to
keep accurate are the ones that are right says something good about how this was maintained.

Per-module gating — so neither application hides behind the other's coverage — is the right call and
is easy to get wrong.

## The two `main` methods are covered without cheating

Rather than excluding the bootstrap classes (the usual escape hatch), each module has a
`shouldBootstrapApplication_whenMainIsInvoked` that calls `main` on a non-web context with its own
throwaway H2 database. That is a genuinely better answer than an exclusion, and the reasoning about
why isolation matters — a second `create-drop` context would wipe the schema other tests are using —
is correct.

## The seed data had never been verified end-to-end. I verified it, and it is right

`QWEN.md` is candid that `data.sql` is not covered by any test (`spring.sql.init.mode=never` in the
test profile), so a broken seed passes `verify` green. I started the API and checked:

| Check | Result |
|---|---|
| Row counts: categories / products / permissions / roles / groups / users | **3 / 7 / 12 / 3 / 3 / 4** — matches README exactly |
| `admin`, `editor`, `viewer`, `ui-service` all authenticate | ✓ all four return 200 on `/api/me` |
| Authority derivation per role | ✓ `admin`/`ui-service` all 12 permissions + `ROLE_ADMIN`; `editor` the 4 catalogue permissions; `viewer` read-only |
| `viewer` POST → 403, `admin` POST → 201 | ✓ |
| 409 on duplicate name, 409 on FK-violating delete | ✓ both, as problem documents |

The seed script also joins by **name rather than by numeric id** (`select r.id, p.id from roles r
join permissions p on p.name in (...)`), which is why it runs unchanged on both H2 and PostgreSQL.
That is a deliberate, non-obvious robustness choice and it works.

## The Testcontainers tier is genuinely load-bearing

`PostgresApiIntegrationTest` runs the whole API against `postgres:18-alpine` and round-trips
`user → user_roles → role → role_permissions → permission`. That is the test that proves the JPA
mapping and the generated join-table DDL are not H2-specific — a real risk given the documented
SQLite failure. It is correctly guarded by `@EnabledIf` so it skips rather than fails without a
runtime, and correctly proven independent of the coverage gate.

The `QWEN.md` notes about rootless Podman are the kind of thing that saves hours: that
`podman.socket` is already active, that Testcontainers cannot find it unaided and needs
`DOCKER_HOST`, and — most valuably — that **Ryuk does *not* need disabling**, correcting an earlier
wrong assumption. Recording a retracted belief is better than silently dropping it.

## The transaction-boundary reasoning is correct in the details

`CategoryService.delete` (and `PermissionService`, `RoleService`) call `flush()` after `deleteById`,
with a comment explaining that without it the FK violation surfaces at commit time, after a 204 has
already been written, and the client gets a 500 instead of a 409. That is right, and it is exactly
the kind of load-bearing line that a later "cleanup" would delete.

Better still, `GroupService.delete` deliberately does **not** flush, and says why:

```java
// No flush here, unlike RoleService and PermissionService: this aggregate owns group_roles
// and nothing foreign-keys onto groups, so the delete cannot raise a constraint violation
// after a 204 has already been written.
```

`UserService.delete` does the same. Documenting an *absence* is harder than documenting a presence,
and doing it here prevents the inconsistency from being "fixed" into a bug.

## The N+1 work is done properly, and tested

`@EntityGraph` on the finders rather than eager fetching on the associations, with the sharpest
instance being `UserRepository.findByUsername` on `{"roles", "roles.permissions"}` — justified
explicitly as the lookup Spring Security performs on *every authenticated request*, so a missing
graph there costs one query per role and one per permission per request.

`UserRepositoryTest` then asserts the graphs with `Hibernate.isInitialized`, because a silently
dropped `@EntityGraph` is a performance regression no functional test would catch. That is the right
instinct: test the property that matters, not just the behaviour.

## `DataIntegrityViolationException` → 409 closes the race the uniqueness design opens

The documented design is "a service pre-check returning a readable 409, plus a database unique
constraint as backstop". A pre-check followed by an insert is a TOCTOU race — two concurrent creates
can both pass. `ApiExceptionHandler` handles `DataIntegrityViolationException` and maps it to 409,
so the backstop degrades to the same status code rather than surfacing as an opaque 500. Verified
live: deleting a referenced category returns a 409 problem document. The design holds under
concurrency, which is more than the documentation claims for it.

## Architecture is consistent and the dependency rule is enforced by structure

Feature-per-aggregate with the same six-part shape across six aggregates; one-way dependencies only
(`product → category`, `user → role → permission`); only owning sides of associations mapped, so
`Category` has no `products` and `Role` no `users` — which is what keeps the package graph acyclic.

`user/` breaks the shape deliberately, with separate `UserCreateRequest` (password `@NotBlank`) and
`UserUpdateRequest` (password optional, `null` means keep the stored hash), and the reasoning is
recorded: a single record with a conditionally-required field would push that rule into the service
as an extra branch. That is the right trade, and `UserResponse` having no password field at all is
asserted by `UserApiTest`.

`RoleResolver` was extracted because two byte-identical copies tripped Sonar's duplication threshold
— an abstraction justified by evidence rather than by taste, and documented as such.

## The coverage-driven UI constraints are documented where they bite

`CrudView` carries a class comment explaining that columns must be method references (they compile
to a direct handle, adding no synthetic method for JaCoCo to demand a test for) and that dialog
buttons go in the body, not the footer (the footer is not a `Component` parent, so its children are
invisible to a headless tree walk). The same reasoning is repeated at the call site in
`CategoryView.configureGrid`.

These constraints look arbitrary to anyone who has not hit them, and they *are* arbitrary — they are
artifacts of the testing strategy. Writing them down at the point of use is exactly right, and it is
why the code has not been "simplified" back into an uncoverable shape.

## The CSRF acceptance is reasoned, not waved through

`SecurityConfig` carries a paragraph explaining why `csrf(disable)` is safe here — `STATELESS`, HTTP
Basic, no cookie, so a cross-site request carries nothing to forge — **and names the condition that
would invalidate it**: "REVISIT THIS if cookie- or session-based authentication is ever introduced".
The same justification is recorded on the SonarQube issue.

That is how an accepted finding should look. The distinction matters given the recorded observation
that SonarQube Community Build performs no taint analysis, so a clean scan is not a security
clearance — the reasoning has to stand on its own, and here it does.

## `@RolesAllowed("ADMIN")` does work — verified through the bytecode

This was an open risk worth closing, because the two halves use different conventions: the
annotation says `ADMIN`, the authority set carries `ROLE_ADMIN`. If Vaadin compared literally, the
console would deny *everyone* including administrators — and, per the docs, no test covers this.

I traced it rather than assumed it:

1. Vaadin's `NavigationAccessControl.getRolesChecker(VaadinRequest)` returns
   `VaadinRequest::isUserInRole` (bootstrap method #3 in the class file:
   `REF_invokeInterface com/vaadin/flow/server/VaadinRequest.isUserInRole`).
2. Spring Security's `SecurityContextHolderAwareRequestWrapper.isUserInRole` delegates to `isGranted`,
   whose bytecode prepends `rolePrefix` when the supplied role does not already start with it:
   `if (!role.startsWith(rolePrefix)) role = rolePrefix + role`.
3. Therefore `@RolesAllowed("ADMIN")` → `isUserInRole("ADMIN")` → matches `ROLE_ADMIN`. ✓

There is also a fallback predicate that always returns `false` when no servlet request is available,
which is why this only holds in a real container — one more reason the headless tests cannot cover it.

Note this confirms the **allow** path only. The **deny** path for a READER-only user remains
unverified, and as [F8](02-p1-documentation-drift.md) explains, curl cannot observe it. That still
needs a Karibu test.

## The documentation is honest about its own gaps

`QWEN.md` and `README.md` volunteer their weaknesses rather than hiding them: that groups have no
effect on authorization, that the permission names are duplicated with nothing tying them together,
that `/h2-console/**` is `permitAll` and must go before deploying, that nothing stops an admin
deleting the last `ADMIN`, that committed BCrypt hashes need rotating, that there are no migrations,
that `data.sql` is untested, and that the modules had never been run together.

This is why the drift findings in [02](02-p1-documentation-drift.md) are worth fixing rather than
reasons to distrust the whole file. A document that lists its own unknowns is a document whose
*knowns* can be relied on — and the coverage numbers, the seed data, and the architecture
descriptions all checked out exactly. The failures are in counts that change often, not in
descriptions of how things work.

# 10. Architecture Decision Records

Each record states the context, the decision, its consequences and the alternatives that were
considered. Several were reached by experiment rather than by reasoning alone, and those say so.

| # | Decision | Status |
| --- | --- | --- |
| [001](#adr-001-feature-per-aggregate-packaging) | Feature-per-aggregate packaging | Accepted |
| [002](#adr-002-two-deployable-applications-that-share-no-code) | Two deployable applications that share no code | Accepted |
| [003](#adr-003-url-level-authorization-instead-of-preauthorize) | URL-level authorization instead of `@PreAuthorize` | Accepted |
| [004](#adr-004-stateless-http-basic) | Stateless HTTP Basic | Accepted |
| [005](#adr-005-records-for-dtos-entities-never-cross-the-boundary) | Records for DTOs; entities never cross the boundary | Accepted |
| [006](#adr-006-owning-side-only-associations) | Owning-side-only associations | Accepted |
| [007](#adr-007-lazy-mappings-with-per-finder-entitygraph) | `LAZY` mappings with per-finder `@EntityGraph` | Accepted |
| [008](#adr-008-h2-in-memory-with-a-generated-schema-and-no-migrations) | H2 in-memory with a generated schema and no migrations | Accepted, expires |
| [009](#adr-009-uniqueness-enforced-twice) | Uniqueness enforced twice | Accepted |
| [010](#adr-010-explicit-flush-inside-delete-transactions) | Explicit `flush()` inside delete transactions | Accepted |
| [011](#adr-011-two-user-request-records-instead-of-one) | Two user request records instead of one | Accepted |
| [012](#adr-012-the-console-authenticates-against-get-apime) | The console authenticates against `GET /api/me` | Accepted |
| [013](#adr-013-the-console-uses-a-shared-service-account) | The console uses a shared service account | Accepted, with a cost |
| [014](#adr-014-vaadins-precompiled-bundle-no-frontend-toolchain) | Vaadin's precompiled bundle, no frontend toolchain | Accepted |
| [015](#adr-015-browserless-ui-testing-with-karibu) | Browserless UI testing with Karibu | Accepted |
| [016](#adr-016-100-coverage-gate-with-no-exclusions) | 100% coverage gate with no exclusions | Accepted |
| [017](#adr-017-guarded-testcontainers-postgresql-tier) | Guarded Testcontainers PostgreSQL tier | Accepted |
| [018](#adr-018-one-nullable-like-pattern-for-search) | One nullable `LIKE` pattern for search | Accepted |
| [019](#adr-019-extract-roleresolver-rather-than-duplicate) | Extract `RoleResolver` rather than duplicate | Accepted |
| [020](#adr-020-accept-sonarqube-s4502-rather-than-re-enable-csrf) | Accept SonarQube S4502 rather than re-enable CSRF | Accepted |
| [021](#adr-021-extract-jpa-mapped-superclasses) | Extract JPA mapped superclasses | Accepted |
| [022](#adr-022-groups-without-user-linkage) | Groups without user linkage | Accepted, incomplete |

---

### ADR-001 Feature-per-aggregate packaging

**Context.** The Spring Initializr default is a layered tree: `controller/`, `service/`,
`repository/`, `model/`. With eight aggregates that puts more than fifty related classes in four
directories, and nothing marks which classes belong together.

**Decision.** One package per aggregate, each with the same six-part shape: entity, repository,
service, controller, request record, response record. Cross-cutting concerns get their own packages
(`api/`, `persistence/`, `security/`, `me/`).

**Consequences.** Adding an entity means copying a known shape. A package's contents are exactly the
things that change together. Dependencies between packages are visible as imports and can be policed
by a rule ("they point one way only"). The cost is that a class's *role* is no longer in its path —
`CategoryController` lives in `category/`, not `controller/`.

**Alternatives.** Layered packages (rejected: scatters one aggregate across the tree). Hexagonal
with ports and adapters (rejected: the interfaces would each have exactly one implementation, and the
indirection would buy nothing at this size).

---

### ADR-002 Two deployable applications that share no code

**Context.** The Vaadin console and the REST API were originally one application with two
`SecurityFilterChain` beans. That produced three concrete defects: the stateless Basic chain and
Vaadin's session chain need opposite session policies; an `/error` dispatch leaked from one chain into
the other; and Vaadin installs a global `SecurityContextHolderStrategy` that broke `@WithMockUser`
across requests.

**Decision.** Split into two Maven modules, each an independently deployable Spring Boot application,
communicating over HTTP. `ui` deliberately does **not** depend on the `api` jar.

**Consequences.** One security policy per process, and all three defects disappeared. The console
exercises the API's real controllers, validation, permission matrix and problem documents, so an API
bug surfaces in the UI instead of being hidden by an in-JVM shortcut. The price is that `ui/dto` holds
hand-maintained copies of the wire records, and a contract change produces a runtime deserialization
failure rather than a compile error. The two applications also now have a startup order dependency and
have never been run together in a test.

**Alternatives.** One application with two chains (rejected: the defects above). Two modules plus a
shared `contract` jar containing only records (not rejected, just not taken yet — it removes the
duplication without re-merging the classpath, and becomes attractive once the wire format stabilises).
Calling the services in-process from the views (rejected: it would bypass exactly the behaviour worth
testing).

---

### ADR-003 URL-level authorization instead of `@PreAuthorize`

**Context.** Each endpoint needs a specific permission. Spring Security offers method security
(`@PreAuthorize` on controller or service methods) and URL matchers in the filter chain.

**Decision.** URL matchers in `SecurityConfig`, with the `GET` rule declared before the catch-all
`/**` rule for every resource.

**Consequences.** The entire access matrix reads in one class. A denial is answered by the filter
chain — the same place that answers an authentication failure — instead of surfacing as an exception
from inside a service transaction, so authorization failures never interact with rollback semantics.
The cost is that the rules are strings in a different file from the endpoints they protect: renaming a
controller mapping silently drops it to `anyRequest().authenticated()`. Rule **order** is load-bearing
and only `SecurityApiTest` would notice a swap.

**Alternatives.** `@PreAuthorize` (rejected: scatters the matrix across six controllers and moves
denials inside transactions). `@PostAuthorize` (rejected: same, plus it evaluates after the work is
done).

---

### ADR-004 Stateless HTTP Basic

**Context.** The API needs authentication with no extra infrastructure.

**Decision.** HTTP Basic against BCrypt hashes in the `users` table, with
`SessionCreationPolicy.STATELESS` and CSRF disabled. No session, no login endpoint, no logout, no
token issuance or refresh.

**Consequences.** Nothing is stored between requests, so CSRF has nothing to defend (see ADR-020) and
horizontal scaling needs no session replication. Every request pays a `findByUsername` and a BCrypt
comparison — the `@EntityGraph` on that finder and BCrypt's own cost parameter are what keep that
affordable. Swapping in JWT or form login means replacing the `httpBasic(...)` call and nothing else
in the model.

**Alternatives.** JWT (rejected: needs issuance, expiry and revocation design that nothing here
requires yet). OAuth2/OIDC (rejected: needs an external identity provider). Form login on the API
(rejected: the console already owns that interaction, and the API's clients are programs).

---

### ADR-005 Records for DTOs, entities never cross the boundary

**Context.** JPA entities carry persistence state, lazy associations and, for `User`, a password
hash.

**Decision.** Every controller receives and returns a Java `record`. Mapping happens in the service,
inside the transaction, through a package-private static `from(entity)` factory on the response
record.

**Consequences.** `spring.jpa.open-in-view=false` is safe. Associations are flattened to ids and
names, so clients need no second round trip and no lazy proxy can escape. JaCoCo filters record
accessors and generated `equals`/`hashCode`/`toString`, which makes adding a DTO nearly free. The cost
is a second set of types to maintain, and JPA entities must stay ordinary mutable classes with a
no-arg constructor — they cannot be records.

**Alternatives.** Serializing entities with `@JsonIgnore` (rejected: one forgotten annotation leaks a
hash or triggers a lazy load). A mapping framework such as MapStruct (rejected: six records with
three to ten fields each do not justify an annotation processor).

---

### ADR-006 Owning-side-only associations

**Context.** Every relationship could be mapped on both sides.

**Decision.** Map only the owning side: `Product.category`, `User.roles`, `Role.permissions`,
`Group.roles`. No `Category.products`, no `Role.users`, no `Permission.roles`, no `Role.groups`.

**Consequences.** The package dependency graph stays acyclic — an inverse collection would make
`category` import from `product`. There is one fewer collection to keep synchronised and one fewer
lazy-load hazard. The cost is that "which categories have products?" cannot be answered in one query;
it needs a projection or a `@Query` written for the purpose.

**Alternatives.** Bidirectional mappings with `mappedBy` (rejected: creates the package cycle and adds
a `synchronize`-style maintenance burden for queries nothing currently needs).

---

### ADR-007 `LAZY` mappings with per-finder `@EntityGraph`

**Context.** Associations default to `LAZY` for `@ManyToMany` and `@ManyToOne` in this codebase, but
responses need them, and `open-in-view` is off.

**Decision.** Keep every mapping `LAZY`; add `@EntityGraph(attributePaths = …)` to the specific
finders whose results are mapped to responses — including redeclaring `findById` where needed.

**Consequences.** The fetch plan is explicit and visible at the repository. `findByUsername` loads
`{roles, roles.permissions}` in one query, which matters because Spring Security calls it on every
authenticated request. `UserRepositoryTest` asserts the graphs with `Hibernate.isInitialized`, because
a dropped graph is a performance regression no functional test catches. The cost is repetition: a new
finder without a graph is a latent `LazyInitializationException` the compiler will not flag.

**Alternatives.** `EAGER` on the mappings (rejected: loads associations for every query, including
`existsBy…` and deletes). `join fetch` in hand-written `@Query` methods (workable, but loses derived
query generation and duplicates JPQL that the graph expresses declaratively). `@EntityGraph` on the
service call via `EntityManager` (rejected: leaks persistence concerns upward).

---

### ADR-008 H2 in-memory with a generated schema and no migrations

**Context.** The system needs a database for development and tests with zero setup.

**Decision.** In-memory H2, `ddl-auto=create-drop`, seeded from `data.sql` with
`defer-datasource-initialization=true`. No Flyway or Liquibase.

**Consequences.** Every start is a known-good dataset; nothing accumulates. The entity annotations are
the single source of truth for the schema, so the schema can never drift from the model. The cost is
severe and explicit: **no data survives a restart**, `data.sql` is untested
(`spring.sql.init.mode=never` under the test profile), and there is no migration history to deploy.
This decision expires the moment any environment holds data that matters.

**Alternatives.** File-based H2 (`jdbc:h2:file:./data/datamodel`) — available today by changing one
URL, but then `data.sql` would duplicate rows on every start. PostgreSQL locally — rejected: no server
is installed and the container tier already proves PostgreSQL compatibility.

---

### ADR-009 Uniqueness enforced twice

**Context.** `Category.name`, `ProductSku.code`, `Customer.email`, `User.username`, `Role.name`,
`Permission.name` and `Group.name` must be unique, and a violation should produce a message a human
can act on.

**Decision.** A service pre-check (`existsBy…`, or `existsBy…AndIdNot` on update) throwing
`ConflictException`, **plus** the database unique constraint, with `ApiExceptionHandler` mapping
`DataIntegrityViolationException` to 409 as the backstop.

**Consequences.** The common case gets a readable message naming the offending value. The rare race —
two concurrent creates both passing the pre-check — still fails safely with a 409 instead of writing
duplicates. Removing either half is a regression: removing the check degrades every message, removing
the constraint makes correctness depend on application code.

**Alternatives.** Constraint only, translating the exception (rejected: the message would have to be
reverse-engineered from a database error string that differs between H2 and PostgreSQL). Pre-check
only (rejected: not race-safe).

---

### ADR-010 Explicit `flush()` inside delete transactions

**Context.** Deleting a category that products still reference raised the foreign-key violation at
**commit time** — after the controller had already written `204`. The client received a 500 with no
usable body.

**Decision.** `CategoryService`, `RoleService` and `PermissionService` call `flush()` immediately
after `deleteById`, inside the transaction, so the violation is raised where the handler can turn it
into a 409. `GroupService`, `ProductService` and `UserService` do not, because nothing foreign-keys
onto `groups`, `products` or `users`.

**Consequences.** Correct status codes on the only path where they were wrong. Each flush carries a
comment saying it is load-bearing, because it looks like noise and a future cleanup pass would
otherwise remove it. The flush does force the SQL earlier than Hibernate would choose, which is
irrelevant for a single-row delete.

**Alternatives.** Pre-counting referencing rows before deleting (rejected: one more query per delete,
and it must be kept in step with every new referencing table). A `@Transactional` boundary around the
controller (rejected: does not change when the violation surfaces).

---

### ADR-011 Two user request records instead of one

**Context.** Creating a user requires a password; updating one must be possible *without* knowing it,
so an account can be disabled or re-roled.

**Decision.** `UserCreateRequest` (`password` `@NotBlank`) and `UserUpdateRequest` (`password`
optional, `null` means keep the stored hash).

**Consequences.** The rule lives in the types, so the service has one `if` rather than a conditional
validation annotation whose message would be wrong half the time. The cost is two nearly identical
records to keep in step. `UserResponse` has no password field of any kind, and `UserApiTest` asserts
neither the field name nor a `$2a$` substring appears.

**Alternatives.** One record with a conditionally-required password (rejected: pushes the rule into
the service as an extra branch and makes the validation message context-dependent). A separate
`PATCH /api/users/{id}/password` endpoint (reasonable, and arguably cleaner, but it adds an endpoint
and a permission for a rule the null already expresses).

---

### ADR-012 The console authenticates against `GET /api/me`

**Context.** The console has no database, so it cannot look a user up or verify a password.

**Decision.** Add `GET /api/me` — authenticated, requiring no permission — returning the caller's
username and authorities. `ApiAuthenticationProvider` presents the submitted credentials there over
Basic; a 200 means they are valid, and the returned authorities become the Spring Security
authorities.

**Consequences.** One source of truth for identity. The password is used for that one call and then
dropped, so no plaintext reaches the session. `@RolesAllowed` on a view matches the `ROLE_`-prefixed
authorities that come back. The cost is that **logging in requires the API to be up**, and a login
costs an extra HTTP round trip.

**Alternatives.** A user store in the console (rejected: two sources of truth for identity, and the
console would need a database). Reusing the API's `UserDetailsService` in-process (rejected: requires
the module dependency ADR-002 refuses).

---

### ADR-013 The console uses a shared service account

**Context.** After login the console holds no user password — only a BCrypt hash it cannot reverse —
and the API refuses its session cookie. Something must supply Basic credentials for data calls.

**Decision.** A dedicated `ui-service` account with the `ADMIN` role, configured in `app.api.*`, used
for every data call.

**Consequences.** No plaintext user password is ever stored in a session. **But the API sees one
identity for all console traffic**, so its per-user permission matrix does not constrain console users
at all — `@RolesAllowed` on each view is the only gate, which makes that annotation load-bearing
rather than decorative. The account's password is a plaintext property in a committed YAML file, and
the API's audit trail cannot attribute a console action to a person.

**Alternatives.** Store the user's plaintext password in the session and replay it (rejected: strictly
worse than the disease). Propagate the operator's identity in a header the API trusts (rejected: an
unauthenticated header granting identity is a privilege-escalation hole). Issue a short-lived token at
login (the right answer — it removes the trade-off entirely — but it needs a token endpoint and an
expiry model that do not exist yet).

---

### ADR-014 Vaadin's precompiled bundle, no frontend toolchain

**Context.** A Vaadin project normally triggers an npm/Vite build. This project authors no JavaScript.

**Decision.** Depend on `vaadin-spring-boot-starter` and bind **only** `prepare-frontend` in the
`vaadin-maven-plugin`. Serve the standard component set from Vaadin's precompiled bundle.

**Consequences.** No Node, npm or Vite install; verified by the absence of `node_modules` and of any
downloaded toolchain in `~/.vaadin` after a full build. Builds are fast and reproducible on a machine
with no frontend tooling. The ~460 files Vaadin writes to `ui/src/main/frontend/generated/` are
framework output, so they are gitignored and excluded from the Sonar scan. `vaadin-dev` must be
declared `optional` or the embedded Tomcat context fails to start with `'vaadin-dev-server' not found`
— a failure no Karibu test can catch. Anything requiring authored client-side code is out of scope by
construction.

**Alternatives.** A full `build-frontend` production build (rejected: needs a Node toolchain for no
benefit, since no custom bundle is produced). A separate SPA talking to the API (rejected: it would
need authored JavaScript and a second deployment pipeline).

---

### ADR-015 Browserless UI testing with Karibu

**Context.** Vaadin views are normally tested with a browser, which is slow and cannot reach 100%
coverage of the Java side.

**Decision.** Karibu Testing 2.8.0 drives the views in a mocked Vaadin session; `ApiClient` is a
Mockito mock; `MockRestServiceServer` covers the client itself.

**Consequences.** Fifteen view tests run in seconds with no browser and no frontend build, and both
API-failure paths are covered. This is what makes the coverage gate reachable for a Vaadin app at all.
The cost is real and shapes the production code: columns must be method references, row actions must
live on the toolbar rather than in a `ComponentRenderer`, and dialog buttons must go in the dialog
body because its footer is not a `Component` parent. None of those are how a Vaadin app would normally
be written.

**Alternatives.** Playwright/Selenium end-to-end tests (rejected: slow, brittle, and still would not
cover every branch). No UI tests (rejected: incompatible with the coverage gate).

---

### ADR-016 100% coverage gate with no exclusions

**Context.** A coverage threshold below 100% invites untested branches to accumulate.

**Decision.** JaCoCo `check` at `verify` demanding 1.00 of INSTRUCTION, BRANCH, LINE, METHOD and CLASS
at BUNDLE level, **per module**, with **zero exclusions**.

**Consequences.** New code ships with its test in the same change, or the build fails. Nothing hides
behind an exclusion list, and neither application hides behind the other's coverage. It also shapes
design in ways that are not accidental: `for` loops instead of streams where a predicate would be
unreachable, an interface instead of a utility class, method references instead of lambdas, and a
`shouldBootstrapApplication_whenMainIsInvoked` test that calls `main` on its own non-web context and
its own `jdbc:h2:mem:bootstrap-probe` database so it cannot wipe the schema other test contexts use.
The gate does not depend on the container tier — the H2-backed tiers reach 100% on their own.

**Alternatives.** A threshold such as 80% (rejected: the ratchet only moves down). Excluding DTOs,
entities and the bootstrap classes (rejected: entities' accessors are real code, and excluding the
bootstrap class hides the only untested `main`).

---

### ADR-017 Guarded Testcontainers PostgreSQL tier

**Context.** H2 is the dev database, but the JPA mapping — especially the generated DDL for three
many-to-many join tables — must not be H2-specific.

**Decision.** One test class runs the whole API against `postgres:18-alpine` via `@ServiceConnection`,
guarded by `@EnabledIf("isContainerRuntimeAvailable")` so it is **skipped, not failed**, with no
runtime reachable. The image tag is pinned explicitly because Testcontainers' `DEFAULT_TAG` is
postgres 9.6.12.

**Consequences.** The mapping, identity generation and foreign-key behaviour are proven on a
production-class database while the rest of the suite stays fast on H2. The build is green with or
without Podman. Rootless Podman needs pointing at explicitly: `testcontainers.dockerHost` defaults to
`unix://${env.XDG_RUNTIME_DIR}/podman/podman.sock` and surefire exports it as `DOCKER_HOST`, because
Testcontainers only probes `/var/run/docker.sock` and the Docker Desktop paths. **Ryuk does not need
disabling** under rootless Podman — that assumption was tested and found wrong.

**Alternatives.** Running the whole suite on PostgreSQL (rejected: slower, and requires a runtime for
every build). Skipping container testing and trusting H2 (rejected: this is how a dialect-specific
mapping defect survives to production).

---

### ADR-018 One nullable `LIKE` pattern for search

**Context.** A list endpoint needs optional case-insensitive search.

**Decision.** `api/Search.likePattern(term)` returns `"%term%"` lower-cased and trimmed, or `null` when
there is nothing to search for. The repository uses a single query with
`:search is null or lower(c.name) like :search`.

**Consequences.** One repository method instead of two, and no branch in the service for JaCoCo to
require a test for. The term is bound as a parameter, so it is not an injection vector — though `%`
and `_` inside it are **not** escaped and act as wildcards, which is a correctness quirk. `Search` is
an **interface with a static method**: a final utility class would still get a private constructor,
which JaCoCo counts as an uncoverable method.

**Alternatives.** Two repository methods and an `if` in the service (rejected: an extra branch and
duplicated JPQL). Specifications/Criteria API (rejected: far more machinery than a single `LIKE`).
Querydsl (rejected: an annotation processor and generated sources for one query).

---

### ADR-019 Extract `RoleResolver` rather than duplicate

**Context.** `UserService` and `GroupService` both needed "resolve these role ids to entities, in the
caller's order, de-duplicated, 404-naming the missing id".

**Decision.** A `@Component` in the `role` package, injected into both. It carries no `@Transactional`
because it always runs inside the caller's transaction.

**Consequences.** Two byte-identical loops became one, which is what pulled the project back under
SonarQube's duplication threshold. Resolution happens **before** anything is mutated, so an unknown id
leaves the target entity untouched rather than half-reassigned. Note that
`RoleService.resolvePermissions` was **not** extracted alongside it — only two copies of *that* loop
would have existed and it lives in the aggregate that owns permissions, so the duplication threshold
was not tripped. Check `/api/measures/search` per file before refactoring: the controllers and services
that share a shape do not trip the 100-token CPD threshold, and inventing an abstraction for them
would be churn.

**Alternatives.** Leave both copies (rejected: measured as duplication by the scanner, and a real
maintenance hazard since the 404 message must name the missing id in both). A generic
`ReferenceResolver<T>` (rejected: two callers, one type each, and the generics would obscure more than
they save).

---

### ADR-020 Accept SonarQube S4502 rather than re-enable CSRF

**Context.** `java:S4502` ("make sure disabling CSRF is safe here") fires on
`csrf(AbstractHttpConfigurer::disable)`.

**Decision.** Accept the finding with a written justification, recorded both in a comment above the
call and on the SonarQube issue.

**Consequences.** The reasoning: CSRF defends *ambient authority* — a session cookie a browser
replays automatically on a forged cross-site request. This API is `STATELESS`, sets no cookie, and
every request carries its own Basic credentials that an attacker's cross-site request cannot supply.
There is nothing for a token to protect, and adding one would impose a handshake on every client.
Re-enabling CSRF without changing the authentication model was measured on 2026-12-02: it fails
**63 of 195 `api` tests**, every one a 403 where a success or a specific error was expected, and it
would also break the console's write path, whose `ApiClient` sends no CSRF token. **The justification
expires the moment cookie- or session-based authentication is introduced on the API.**

**Alternatives.** Re-enable CSRF (rejected: see above). Mark it "won't fix" silently (rejected: an
unexplained accepted security finding is indistinguishable from an overlooked one).

---

### ADR-021 Extract JPA mapped superclasses

**Context.** Five entities repeated the same `@Id` block verbatim, and `Product` and `User` repeated an
identical `@PrePersist`/`@PreUpdate` timestamp pair. SonarQube measured the duplication at 4.7%.

**Decision.** `AbstractEntity` (`@Id` + identity generation) and `AbstractAuditedEntity` (extends it,
adds `createdAt`/`updatedAt` and the callbacks) in `com.example.datamodel.persistence`, both
`@MappedSuperclass`.

**Consequences.** Duplicated lines fell from 94 to 54 (4.7% → 2.7%) and total instructions from 2007
to 1982. The column mapping is **identical** to declaring the columns inline, verified by dumping
Hibernate's DDL script after the refactor. The timestamp pair was the extraction worth doing on merit
alone: both columns are `not null`, so an entity that half-copied the callback would fail on insert
instead of degrading quietly. Note the callbacks only fire on an actual flush, so their tests live in
the `@DataJpaTest` tier.

**Alternatives.** Hibernate Envers or Spring Data JPA auditing (`@CreatedDate`/`@LastModifiedDate` with
an `AuditingEntityListener`) — both rejected as heavier than two `Instant` columns and a pair of
callbacks, and neither needed until there is an "audit" requirement rather than a timestamp one.

---

### ADR-022 Groups without user linkage

**Context.** The requirement was "a role can be added to multiple groups, and a group can have
multiple roles".

**Decision.** Implement exactly that: `Group` ↔ `Role`, many-to-many, owning side `Group.roles`.

**Consequences.** The association is the one part of the model with **no effect on authorization**.
`SecurityUser.from(user)` walks `user.getRoles()` and never looks at groups — and could not, because
nothing links a user to a group. Joining a role to a group changes what no user may do. This is
recorded here rather than papered over, because a reader of the schema will reasonably assume groups
grant access. Making them do so needs a `User` ↔ `Group` association with its join table, and folding
group-derived roles into `SecurityUser`'s authority walk.

**Alternatives.** Add `User` ↔ `Group` now (not taken: it was not asked for, and it changes the
authority derivation that `SecurityApiTest` pins down). Drop groups (rejected: the requirement named
them).

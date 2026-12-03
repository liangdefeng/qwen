# 8. Testing Strategy

## 8.1 Numbers

Verified by `./mvnw clean verify` on this worktree: **BUILD SUCCESS**, 297 tests, 0 failures,
0 errors, 0 skipped, and `All coverage checks have been met` in both modules.

| Module | Tests | Instructions | Branches | Lines | Methods | Classes |
| --- | --- | --- | --- | --- | --- | --- |
| `api` | 269 | 3332 / 3332 | 86 / 86 | 682 / 682 | 284 / 284 | 60 / 60 |
| `ui` | 28 | 884 / 884 | 12 / 12 | 167 / 167 | 52 / 52 | 18 / 18 |
| **Total** | **297** | **100%** | **100%** | **100%** | **100%** | **100%** |

Complexity counters are also 100% (327/327 and 58/58) though the gate does not require them.
HTML reports land in `<module>/target/site/jacoco/index.html`.

## 8.2 The `api` tiers

| Tier | Count | Harness | Classes |
| --- | --- | --- | --- |
| Service unit | 111 | JUnit + Mockito (`@ExtendWith(MockitoExtension.class)`, BDDMockito `given/willReturn/then`), **no Spring context** | `CategoryServiceTest` 13, `ProductServiceTest` 17, `CustomerServiceTest` 11, `OrderServiceTest` 17, `PermissionServiceTest` 11, `RoleServiceTest` 13, `RoleResolverTest` 4, `GroupServiceTest` 12, `UserServiceTest` 13 |
| API | 118 | `@SpringBootTest` + `@AutoConfigureMockMvc` + `@Transactional`, MockMvc through the **real filter chain** | `CategoryApiTest` 13, `ProductApiTest` 15, `CustomerApiTest` 14, `OrderApiTest` 18, `PermissionApiTest` 12, `RoleApiTest` 14, `GroupApiTest` 14, `UserApiTest` 18 |
| Repository slice | 15 | `@DataJpaTest` on an embedded database | `ProductRepositoryTest` 6, `ProductSkuRepositoryTest` 3, `UserRepositoryTest` 6 |
| Security | 16 | `@SpringBootTest` + MockMvc, **no** class-level mock user | `SecurityApiTest` |
| Container | 7 | Testcontainers `postgres:18-alpine` + `@ServiceConnection` | `PostgresApiIntegrationTest` |
| Context | 2 | `@SpringBootTest` smoke + a `main()` bootstrap probe | `DataModelApiApplicationTests` |

Each tier is chosen for what only it can prove:

- **Unit tests** pin down business rules in under a second: not-found and conflict paths, that the
  category lookup is skipped when `categoryId` is unchanged, that an unknown role or permission id
  leaves the entity untouched, that `UserService` *delegates* hashing to `PasswordEncoder` rather
  than re-implementing it, that omitting a password on update preserves the stored hash, that the
  same SKU sent twice in one request is rejected, and the whole order lifecycle — stock decrement,
  price snapshot, the status transition table, and that two lines asking for the same product cannot
  between them oversell it. `PasswordEncoder` is a mock here — these tests assert delegation, not BCrypt.
- **API tests** assert real HTTP: status codes, `Location` headers, the `PagedModel` JSON shape, the
  `?search=` filter, RFC 9457 bodies. `UserApiTest` also asserts the response contains no password
  field and no BCrypt hash; `OrderApiTest` asserts that a `unitPrice` smuggled into the request body
  is ignored in favour of the product's own.
- **Repository slices** cover derived queries, paging, the `@PrePersist`/`@PreUpdate` callbacks, the
  database unique constraint behind the SKU pre-check, and — via `Hibernate.isInitialized` — that the
  `@EntityGraph` declarations really do load eagerly instead of fanning out into N+1.
  `ProductRepositoryTest` additionally asserts that a paged find still returns a full page when every
  row carries several SKUs; that is the regression guard for keeping a to-many out of a paged graph.
- **`SecurityApiTest`** covers the 401/403/200 matrix end to end, plus authority derivation and
  de-duplication across two roles sharing a permission, and the read/write split on the newer
  resources — a `READER` may `GET /api/customers` but not `POST` to it.
- **The container tier** proves the JPA mapping — including the generated DDL for all three join
  tables — holds on PostgreSQL and not only on H2. One test round-trips the whole order graph
  (`orders → order_items → products → categories`) with the `@Enumerated(STRING)` status column and
  the persisted stock decrement, which is the mapping most likely to be dialect-sensitive.

## 8.3 The `ui` tiers

| Tier | Count | Harness | Classes |
| --- | --- | --- | --- |
| Client | 10 | `MockRestServiceServer` and Mockito, no Spring context | `ApiClientTest` 7, `ApiAuthenticationProviderTest` 3 |
| View | 16 | **Karibu Testing** in a mocked Vaadin session | `CategoryViewTest` 13, `HomeViewTest` 1, `LoginViewTest` 1, `MainLayoutTest` 1 |
| Context | 2 | `@SpringBootTest` smoke + `main()` probe | `UiApplicationTests` |

`ApiClientTest` asserts **what actually goes over the wire** — the `Authorization` header, whether the
`search` query parameter is present or omitted, request bodies, the paged envelope, and that an error
status becomes an `ApiCallException` carrying the status. `ApiAuthenticationProviderTest` covers login
success, rejection as `BadCredentialsException`, and that no plaintext is retained.

`CategoryViewTest` shows the view pattern:

```java
MockVaadin.setup(new Routes(), UI::new);
this.api = mock(ApiClient.class);
given(this.api.findAll(any(), any(), eq(CategoryResponse.class))).willReturn(List.of(HARDWARE));
this.view = new CategoryView(this.api);
UI.getCurrent().add(this.view);
// … _get(TextField.class), _setValue, _click, _assertNoDialogs …
MockVaadin.tearDown();
```

Grid contents, dialogs, search, the save-failure path (dialog stays open), the delete-confirmation
path and both API-failure notifications are all driven **without a browser and without a frontend
build**. That is what makes 100% coverage of Vaadin views reachable at all — and it is what imposes
the three structural constraints in [07-ui-console-design](07-ui-console-design.md#72-crudviewt--the-screen-pattern).

## 8.4 The 100% coverage gate

JaCoCo 0.8.16 (confirmed to instrument Java 25 class files) is bound into the build with three
executions: `prepare-agent`, `report` at `test`, and `check` at `verify` demanding **1.00** of
INSTRUCTION, BRANCH, LINE, METHOD and CLASS at BUNDLE level.

- **Applied per module,** so neither application hides behind the other's coverage. The parent
  (`packaging=pom`) is unaffected because JaCoCo's report and check goals skip themselves when there
  is no execution data.
- **There are no exclusions.** Rather than excluding the bootstrap classes,
  `shouldBootstrapApplication_whenMainIsInvoked` calls `main` with
  `--spring.main.web-application-type=none` and its own `jdbc:h2:mem:bootstrap-probe` database. That
  isolation matters: a second context running `create-drop` against the shared `datamodel` database
  would wipe the schema other test contexts are using.
- `./mvnw test` runs the tests and writes the report without enforcing; **`./mvnw verify` is the
  gate.**

### How JaCoCo counts, and what that changes in the code

| Behaviour | Consequence |
| --- | --- |
| Record accessors and generated `equals`/`hashCode`/`toString` are **filtered out** | Verified in `jacoco.xml`, where a DTO record shows only `<init>` and its `from(...)`. Adding a response record is nearly free. |
| **Entity accessors are *not* filtered** | Every getter and setter on an `@Entity` counts and must be reached by a test. Do not add a setter nothing calls. This is why the `Set` associations expose a getter only. |
| Repository interfaces are not counted | No code, and Spring Data's implementation is a runtime proxy. |
| **Lambdas are separate synthetic methods** | `() -> notFound(id)` is covered only if some test takes that branch; a `stream().filter(x -> …)` predicate is covered only if the stream is non-empty. |

That last row is exactly why `RoleService.resolvePermissions`, `RoleResolver.resolve` and
`UserService`'s role resolution are **plain `for` loops rather than streams** — their branches are
reachable without conjuring a non-empty stream. It is also why `Search` is an interface (a utility
class's private constructor would count as an uncoverable method) and why views use method references
instead of lambdas.

### The gate is independent of the container tier

`./mvnw -pl api clean verify` passes identically with the PostgreSQL tests running (269 run,
0 skipped) and with them skipped for want of a runtime (269 run, 7 skipped) — same counters,
3332/3332 instructions and 86/86 branches. Force the skip path with
`-Dtestcontainers.dockerHost=unix:///tmp/not-a-socket` to prove it.

## 8.5 Testcontainers wiring

All of it lives in the root `pom.xml`:

```xml
<testcontainers.dockerHost>unix://${env.XDG_RUNTIME_DIR}/podman/podman.sock</testcontainers.dockerHost>
```

Surefire exports that as `DOCKER_HOST`. Testcontainers only probes `/var/run/docker.sock` and the
Docker Desktop paths, so it **cannot find rootless Podman unaided** — this property is what makes the
container tier work on this machine. Override with `-Dtestcontainers.dockerHost=unix:///path/to/socket`.

Dependencies, all `test` scope: `spring-boot-testcontainers`, `testcontainers-junit-jupiter`,
`testcontainers-postgresql`, `postgresql`. Boot 4.1.3 manages the versions; Testcontainers resolves to
2.0.5.

**Two prior assumptions here were wrong — do not repeat them:**

- `podman.socket` is already active; no manual `systemctl --user start` is needed. If the container
  tier ever skips unexpectedly, check `systemctl --user is-active podman.socket` first.
- **Ryuk does *not* need disabling under rootless Podman.** It starts, registers, and reaps the
  containers even when the JVM is killed mid-run. Do not set `TESTCONTAINERS_RYUK_DISABLED`.

## 8.6 Conventions

- **Profile:** tests activate `test` via `@ActiveProfiles("test")` →
  `src/test/resources/application-test.yml`, which sets `spring.sql.init.mode=never` so each test
  starts from an empty database and creates only the rows it asserts on.
- **Naming:** `shouldExpectedBehavior_whenCondition` for the Mockito unit tests, the container tier and
  the bootstrap probes. The API, repository, security and UI tests still use descriptive names such as
  `createsCategoryAndReturns201WithLocation`. Both styles coexist; rename opportunistically when
  touching those files rather than in a sweep.
- **Security in tests:** API test classes carry a class-level `@WithMockUser` granting only the
  authorities they need, which keeps the filter chain **active**.
- **Isolation:** `@Transactional` on API tests rolls back after each test, so they share a database
  but not state.

> **Never "fix" a 401 by adding `@AutoConfigureMockMvc(addFilters = false)`.** That switches the
> filter chain off and silently stops testing authorization while the build stays green.

## 8.7 Test traps already paid for

Each of these cost real debugging time and is recorded so it is not paid twice.

| Trap | Detail |
| --- | --- |
| **Never create `src/test/resources/application.yml`** | It *shadows* `src/main/resources/application.yml` instead of overriding it, silently dropping every main property from all tests. Profile-specific files load *in addition to* the main one — that is why `application-test.yml` exists. The only symptom is a stray `spring.jpa.open-in-view is enabled by default` warning. |
| `@PreUpdate` needs a real flush | `@Transactional` API tests roll back without flushing, so the callback never ran. Timestamp assertions belong in the `@DataJpaTest` tier. |
| Covering a 404 does not cover the happy path | A controller's not-found branch and its success branch are separate methods for JaCoCo. |
| Foreign-key delete tests | `entityManager.flush()` then `clear()` first, otherwise Hibernate's pre-flush transience check fires `TransientPropertyValueException` before the constraint does. After a request that fails at flush time, `clear()` again before querying — the failed statement is still queued and auto-flush re-runs it. |
| `jsonPath` numbers | Parsed as `Integer`; compare ids with `id.intValue()`. Reading the body directly is worse: `Long id = JsonPath.read(body, "$.id")` throws `ClassCastException`. Read into a `Number` and call `.longValue()`. |
| Jackson serializes nulls | `jsonPath("$.description").doesNotExist()` fails on a null field — it is present with value `null`. Use a null matcher, or assert against the entity. |
| `clean` after deleting or renaming a resource file | Maven does not prune `target/`, so the stale copy stays on the classpath and keeps affecting builds. This caused a genuinely confusing failure here. |
| Boot 4 test-annotation packages | `@DataJpaTest` → `org.springframework.boot.data.jpa.test.autoconfigure`; `@AutoConfigureMockMvc`/`@WebMvcTest` → `org.springframework.boot.webmvc.test.autoconfigure`; `@AutoConfigureTestDatabase` → `org.springframework.boot.jdbc.test.autoconfigure`. Only `@SpringBootTest` kept its old package. |

## 8.8 What the suite does not cover

| Gap | Why it matters |
| --- | --- |
| **`data.sql` is untested** | `spring.sql.init.mode=never` under the `test` profile. A broken seed script passes `./mvnw clean verify` green. It was verified by starting the app and driving it with `curl`; a future edit will not be caught. |
| **The two applications are never run together** | No test boots `api` and `ui` side by side, so the console logging in against a live API is untested. |
| **View-level authorization** | `@RolesAllowed` denial is not verified at runtime; it needs a Karibu test with `MockVaadin.login(...)` and a READER-only principal. |
| **Real-browser behaviour** | Karibu drives the component tree, not the client. Rendering, the Vaadin dev-server handshake and CSS are unexercised — which is how the missing `vaadin-dev` dependency escaped notice until a real `spring-boot:run`. |
| **Concurrency** | No test races two writes. There is no optimistic locking to test (see [06-persistence-design](06-persistence-design.md#68-concurrency-and-connections)). |
| **Performance** | No load or query-count assertions beyond the `Hibernate.isInitialized` graph checks. |

# 6. Persistence Design

## 6.1 Datasource and schema lifecycle

```yaml
spring:
  datasource:
    url: jdbc:h2:mem:datamodel;DB_CLOSE_DELAY=-1
    username: sa
    password: ""
  jpa:
    hibernate:
      ddl-auto: create-drop
    defer-datasource-initialization: true
    open-in-view: false
```

`spring.sql.init.mode` is **not set** in the main configuration, so Boot's default (`embedded`)
applies and `data.sql` runs because H2 is an embedded database. The `test` profile overrides it to
`never` so each test starts empty.

The schema is **generated from the entity annotations** on every start and dropped on shutdown.
`defer-datasource-initialization=true` is what makes `data.sql` run *after* Hibernate has created the
tables rather than before them — without it the seed script fails on missing tables.

Nothing survives a restart. That is the intended development behaviour: a known-good dataset on every
boot. For persistence across runs, point `spring.datasource.url` at `jdbc:h2:file:./data/datamodel`;
for a real server, change the URL and add the matching driver dependency at `runtime` scope.

**There are no versioned migrations.** No Flyway, no Liquibase. Acceptable while the database is
in-memory and disposable; a hard prerequisite before any environment holding data that matters.
Recorded as [gap G-1](11-known-gaps-and-risks.md).

## 6.2 `open-in-view=false` and where mapping happens

The session does **not** stay open across view rendering. That is only safe because of a rule followed
everywhere in the codebase:

> Entity → response-record mapping happens **inside the service transaction**.

`ProductResponse.from(product)` touches `product.getCategory().getName()`. Called inside
`ProductService.findById`'s transaction with the category already fetched, it works. Called during
Jackson serialization after the transaction closed, it would throw `LazyInitializationException`. The
response records are plain data, so serialization has nothing lazy left to touch.

## 6.3 Transaction boundaries

| Layer | Annotation |
| --- | --- |
| Service read methods | `@Transactional(readOnly = true)` |
| Service write methods | `@Transactional` |
| `DatabaseUserDetailsService.loadUserByUsername` | `@Transactional(readOnly = true)` |
| `RoleResolver` | **none** — it always runs inside the calling service's transaction |
| Controllers | never transactional |

One transaction per service call, no nesting. A controller method invokes exactly one service method.

## 6.4 Fetch strategy and N+1 avoidance

**Every association is `FetchType.LAZY` in the mapping.** Eager loading is opt-in per finder, via
`@EntityGraph`, so the query plan is visible at the repository and a forgotten graph is a fixable
omission rather than an invisible default.

| Repository | Finder | Graph |
| --- | --- | --- |
| `ProductRepository` | `findAll(Pageable)` | `category` |
| | `findByCategoryId(Long, Pageable)` | `category` |
| | `findById(Long)` | `category`, `skus` |
| `OrderRepository` | `findAll(Pageable)` | `customer` |
| | `findByCustomerId(Long, Pageable)` | `customer` |
| | `findById(Long)` | `customer`, `items`, `items.product` |
| `UserRepository` | `findByUsername(String)` | `roles`, `roles.permissions` |
| | `findAll(Pageable)` | `roles` |
| | `findById(Long)` | `roles` |
| `RoleRepository` | `findAll(Pageable)` | `permissions` |
| | `findById(Long)` | `permissions` |
| `GroupRepository` | `findAll(Pageable)` | `roles` |
| | `findById(Long)` | `roles` |

### Why the to-many collections are absent from the paged graphs

`Product.skus` and `Order.items` appear **only** in the `findById` graphs, never in a paged finder.
Fetching a to-many alongside `firstResult`/`maxResults` makes Hibernate apply the limit to the
*joined* rows and then de-duplicate in memory — it logs `HHH90003004` and hands back a short page.
With two SKUs per product, a page of two would come back holding one product.

Both collections are `@BatchSize(size = 100)` instead, so touching them inside the service
transaction costs **one** extra query for the whole page rather than one per row. A to-one like
`category` or `customer` has no such problem and stays in every graph.

`ProductRepositoryTest.pagedFindReturnsFullPagesEvenThoughEachProductHasSeveralSkus` exists purely to
catch a regression here, and the PostgreSQL tier repeats it against a real database.

### `isInitialized` proves nothing unless the persistence context is cleared

An `isInitialized` assertion on an entity you just saved reads the collection **you populated in
memory**, not one the database loaded. The finder returns the same managed instance `save()` left
behind, so the assertion passes whether or not the `@EntityGraph` exists — it is decoration, not a
test.

`UserRepositoryTest` had exactly this bug: all three of its graph assertions passed with every
`@EntityGraph` deleted from `UserRepository`. That was verified by deleting them and re-running, not
reasoned about. Both it and `ProductRepositoryTest` now `entityManager.flush()` then `clear()` before
reloading, and with the graphs removed all three assertions fail as they should.

**Any new graph assertion must clear the persistence context first.**

### The one that matters most

`UserRepository.findByUsername` is the lookup Spring Security performs on **every authenticated
request**. Its graph is `{roles, roles.permissions}` — two levels. Without it, authenticating a user
with *n* roles costs 1 + *n* + *n·m* queries per request. With it, one.

`UserRepositoryTest` asserts the graphs with `Hibernate.isInitialized`, because a silently dropped
`@EntityGraph` is a performance regression that no functional test would catch: the response JSON
would be identical, just slower.

### Why `findById` is redeclared just to add a graph

Overriding `Optional<T> findById(Long)` in the repository interface with an `@EntityGraph` is the
cheapest way to make a single-resource read eager without touching call sites. It does mean the graph
is declared separately in each of the four repositories that need it, and a new finder added without
one is a latent `LazyInitializationException` under `open-in-view=false`. The tests catch it; the
compiler does not.

## 6.5 Query design

| Kind | Examples | Why |
| --- | --- | --- |
| Derived `existsBy…` | `existsByName`, `existsBySku`, `existsByUsername`, and the `…AndIdNot` variants | The uniqueness pre-check that produces a readable 409. `AndIdNot` is what lets an update keep its own name. |
| Derived finders | `findByCategoryId`, `findByUsername` | No hand-written query to get wrong |
| One `@Query` | `select c from Category c where :search is null or lower(c.name) like :search` | A nullable pattern in a single query instead of two methods, so the service has no branch to cover |

### The search pattern

`api/Search.likePattern(term)` returns `"%" + term.toLowerCase(Locale.ROOT).trim() + "%"`, or `null`
when there is nothing to search for. `null` is what lets the query use one `:search is null or …`
predicate. The term is bound as a **parameter**, never concatenated, so it is not an injection vector;
note that `%` and `_` inside a user's search term are *not* escaped, so they act as wildcards — a
correctness quirk, not a security one.

`Search` is an **interface with a static method** rather than a final class with a private
constructor. A utility class still gets a constructor, which JaCoCo counts as an unreachable method
under the 100% gate; an interface has none.

Only `CategoryRepository` has a search query today. See
[gap G-8](11-known-gaps-and-risks.md).

## 6.6 Flush placement and the 409-on-delete rule

Deleting a row that other rows reference must answer `409`. Without an explicit flush the
foreign-key violation surfaces **at commit time**, after the controller has already written `204`, and
the client receives a `500` with no usable body.

```java
this.categories.deleteById(id);
// Flush inside the transaction so a foreign-key violation from products still
// referencing this category is raised here and can be answered with 409.
this.categories.flush();
```

`CategoryService`, `ProductService`, `CustomerService`, `RoleService` and `PermissionService` do this.
`GroupService`, `OrderService` and `UserService` deliberately do not — nothing foreign-keys onto
`groups`, `orders` or `users`, so there is no violation to surface. Each flush carries a comment
explaining that it is load-bearing.

> **`ProductService` joined the flushing set only when the order aggregate landed.** Nothing
> referenced `products` until `order_items.product_id` existed, so omitting the flush was correct and
> then silently stopped being correct: deleting an ordered product would have written a `204` and
> failed at commit. Adding a foreign key can change the delete semantics of an aggregate you are not
> otherwise touching — re-check this list whenever you add one.

`ApiExceptionHandler` maps both paths to 409: `ConflictException` from a service pre-check, and
`DataIntegrityViolationException` as the backstop for the race the pre-check cannot close.

> **Test trap this creates:** API tests are `@Transactional` and share one persistence context with
> the code under test. To exercise a delete that should hit a foreign key, `entityManager.flush()`
> then `clear()` first — otherwise Hibernate's pre-flush transience check fires
> `TransientPropertyValueException` before the constraint does. After a request that fails at flush
> time, `clear()` again before querying, because the failed statement is still queued and auto-flush
> re-runs it.

### Write ordering: inserts are flushed before collection removes

Hibernate's action queue orders entity **inserts ahead of collection removes**. Replacing a child set
by `clear()` and then re-adding therefore violates a unique constraint on any child present in both
the old and the new set — the new row is inserted while the old one still exists.

`ProductService.replaceSkus` flushes between the two steps:

```java
product.getSkus().clear();
this.products.flush();   // the orphan deletes execute here, before any insert is queued
codes.forEach(product::addSku);
```

The alternative is diffing the collection — remove what is gone, add what is new, leave the rest
untouched. That avoids the churn but costs extra branches, and under a 100% gate every branch needs a
test. Verified against the running application rather than only under MockMvc: a `PUT` that retains
`HW-0001` while dropping and adding siblings returns 200.

## 6.7 Database portability

### PostgreSQL is exercised, not assumed

`PostgresApiIntegrationTest` runs the whole API — schema generation, all three many-to-many join
tables, CRUD, security — against a containerized `postgres:18-alpine` via `@ServiceConnection`. One
test round-trips `user → user_roles → role → role_permissions → permission` and
`group → group_roles → role`, then authenticates through it. That is what proves the mapping is not
H2-specific. The rest of the suite stays on H2 so it remains fast.

The class is guarded by `@EnabledIf("isContainerRuntimeAvailable")`, so with no runtime reachable it
is **skipped, not failed**. The image tag is pinned explicitly because Testcontainers'
`DEFAULT_TAG` for PostgreSQL is 9.6.12.

The coverage gate does **not** depend on this tier: `./mvnw -pl api clean verify` passes identically
with the seven PostgreSQL tests running (269 run, 0 skipped) and with them skipped (269 run,
7 skipped) — same counters, 3332/3332 instructions.

There is still **no PostgreSQL server installed locally, no `postgres` profile and no migrations**.
Adopting PostgreSQL for real means the driver at `runtime` scope, a profile, and versioned migrations
first.

### SQLite was tried and rejected

Hibernate's community `SQLiteDialect` emits a **table-level** `primary key (id)` instead of SQLite's
inline `INTEGER PRIMARY KEY` rowid alias, so identity columns never auto-generate: inserts land with
`NULL` ids and Hibernate reads those rows back as `null` entities. Symptoms were NPEs inside
`Page.getContent()`, `404` instead of `204` on delete, and a missing `409`. Do not retry without
addressing the dialect's identity mapping.

## 6.8 Concurrency and connections

`spring.threads.virtual.enabled=true` in both modules. Request handling runs on virtual threads, which
suits the blocking JDBC workload — a blocked virtual thread costs almost nothing, so there is no
reason to reach for reactive JPA or a manual thread pool. Verified by the request threads being named
`tomcat-handler-N` rather than Tomcat's platform-thread `http-nio-<port>-exec-N`.

HikariCP's pool size is left at Boot's default. No connection-pool tuning has been done or measured.

There is **no optimistic locking** — no `@Version` column anywhere. Two concurrent `PUT`s to the same
resource are last-write-wins. Acceptable for an admin console; a real multi-writer deployment needs a
version field and a 409 on mismatch.

## 6.9 Identity generation

`GenerationType.IDENTITY` for every entity, declared once in `AbstractEntity`. Ids are database-assigned
and never accepted from a client. This works on H2 and PostgreSQL alike — the container tier proves it
— and is exactly what broke on SQLite.

A consequence worth knowing: with `IDENTITY`, Hibernate cannot batch inserts, and the id is unknown
until the `INSERT` executes. Neither matters at this scale; both would at a higher one.

# 2. Architecture

## 2.1 Logical view

The system is organised around **aggregates**, not around technical layers. There is no
`controller/`, `service/`, `repository/` tree; each business concept owns a package containing all of
its own layers.

```mermaid
graph TB
    subgraph "api module — com.example.datamodel"
        subgraph "catalogue"
            CAT[category]
            PROD[product]
        end
        subgraph "orders"
            CUST[customer]
            ORD[order]
        end
        subgraph "access control"
            USR[user]
            ROL[role]
            PERM[permission]
            GRP[group]
        end
        subgraph "cross-cutting"
            SEC[security]
            ME[me]
            APIX[api — web concerns]
            PERS[persistence — mapped superclasses]
            BOOT[DataModelApiApplication]
        end
    end

    subgraph "ui module — com.example.datamodel.ui"
        VIEWS[views: Home, Login, MainLayout, CrudView, CategoryView]
        UIC[api — ApiClient and friends]
        UIDTO[dto — local copies of wire records]
        UISEC[security — login chain and provider]
    end

    PROD --> CAT
    ORD --> CUST
    ORD --> PROD
    USR --> ROL
    ROL --> PERM
    GRP --> ROL
    SEC --> USR
    ME --> SEC
    CAT --> APIX
    CAT --> PERS
    VIEWS --> UIC
    UISEC --> UIC
    UIC --> UIDTO
    UIC -. HTTP only .-> BOOT
```

Every arrow is a compile-time dependency, and they all point one way. The dashed arrow is the only
link between the two modules: **HTTP, at runtime**.

## 2.2 The two-module split

`api` and `ui` are separately deployable Spring Boot applications in one Maven reactor
(`packaging=pom` at the root).

| | `api` | `ui` |
| --- | --- | --- |
| Artifact | `api/target/api-0.0.1-SNAPSHOT.jar` | `ui/target/ui-0.0.1-SNAPSHOT.jar` |
| Default port | 8080 | 8081 |
| Database | H2 in-memory, schema from annotations | **none** |
| Security model | Stateless HTTP Basic | Session-based form login |
| Vaadin | absent | present |
| Depends on the other | no | **no** |

### Why they share no code

The obvious design — a shared `common` module holding the DTO records — was rejected. `ui` does not
depend on the `api` jar because that would put Hibernate, the JPA entities and the entire persistence
layer on the console's classpath, which is precisely what deploying them separately is meant to
avoid. The price is explicit and accepted: `ui/dto` holds its **own copies** of the wire records, kept
in step by hand.

```
api/src/main/java/com/example/datamodel/category/CategoryResponse.java   (id, name, description)
ui/src/main/java/com/example/datamodel/ui/dto/CategoryResponse.java      (id, name, description)  ← a copy
```

A drift between the two surfaces as a deserialization failure in the console, and `ApiClientTest` is
where to look first. The alternative that would remove the duplication without re-merging the
classpath — a published, separately versioned wire-contract module containing *only* records — is a
reasonable next step once the contract stabilises. See
[ADR-002](10-architecture-decisions.md#adr-002-two-deployable-applications-that-share-no-code).

### Why they are separate processes rather than one app with two filter chains

They were originally one application. Splitting them removed a specific cluster of defects: the
stateless Basic chain and Vaadin's session chain need opposite session policies; an `/error` dispatch
leaked from one chain into the other; and Vaadin installs a global `SecurityContextHolderStrategy`
that broke `@WithMockUser` across requests. One process per policy made all three disappear. The
rationale is recorded in the `UiSecurityConfig` class comment.

## 2.3 The startup dependency

**The API must be running before the console can log anyone in.** The console has no user store; it
authenticates a login by presenting the submitted credentials to `GET /api/me`. If the API is down,
every login fails — there is no cached or local fallback by design.

## 2.4 The aggregate package shape

Eight aggregates exist, each with the same six-part structure. Copy it when adding an entity. Two
carry extra files: `product/` adds `ProductSku` and its repository, and `order/` adds the `OrderItem`
entity, the `OrderStatus` enum and a second request record for the status sub-resource.

```
com.example.datamodel.<thing>/
├── <Thing>.java            JPA entity — never leaves the service layer
├── <Thing>Repository.java  extends JpaRepository; derived queries + @EntityGraph live here
├── <Thing>Service.java     @Transactional boundary, business rules, entity→DTO mapping
├── <Thing>Controller.java  REST endpoint, HTTP translation only — kept thin
├── <Thing>Request.java     record carrying the Bean Validation annotations
└── <Thing>Response.java    record with a package-private static from(entity) factory
```

| Layer | Responsibility | Deliberately does *not* do |
| --- | --- | --- |
| Controller | Translate HTTP: bind `@Valid` bodies, build `Location` URIs, set status codes, wrap pages in `PagedModel` | Contain business rules, touch a repository, or see an entity |
| Service | Own the transaction, enforce uniqueness, resolve referenced ids, map entity → response record | Know about HTTP, `HttpServletRequest` or status codes |
| Repository | Own queries: derived finders, `existsBy…` pre-checks, `@EntityGraph`, one `@Query` for search | Contain business logic |
| Request record | Carry input validation at the boundary | Reach the persistence layer |
| Response record | Carry output; flatten associations to ids and names | Expose persistence state, lazy proxies or password hashes |

`from(entity)` is **package-private** on every response record: the mapping is an implementation
detail of the aggregate, callable from its own service and its own tests and from nowhere else.

### The one deliberate break in the shape

`user/` has **two** request records:

- `UserCreateRequest` — `password` is `@NotBlank @Size(min = 8, max = 72)`
- `UserUpdateRequest` — `password` is only `@Size(min = 8, max = 72)`; `null` means *keep the stored
  hash*

That null is what makes "disable this account" or "change these roles" possible without knowing the
password. A single record with a conditionally-required field would push the rule into the service as
an extra branch; two records put it in the type. `UserResponse` has no password field of any kind.

## 2.5 Cross-cutting packages

| Package | Contents | Why it is not an aggregate |
| --- | --- | --- |
| `api/` | `NotFoundException` (→404), `ConflictException` (→409), `ApiExceptionHandler` (`@RestControllerAdvice`), `Search` | Web concerns shared by every aggregate |
| `persistence/` | `AbstractEntity` (`@Id` + identity generation), `AbstractAuditedEntity` (adds `createdAt`/`updatedAt` and the `@PrePersist`/`@PreUpdate` callbacks) | Both are `@MappedSuperclass`; the generated schema is byte-identical to declaring the columns inline |
| `security/` | `SecurityConfig`, `DatabaseUserDetailsService`, `SecurityUser` | Depends on `user`; it is infrastructure, not a resource |
| `me/` | `MeController`, `MeResponse` | Reads the `Authentication` token; touches no repository |

`Search` is an **interface with a static method**, not a final class with a private constructor. The
reason is the coverage gate: a utility class still gets a constructor, which JaCoCo counts as an
unreachable method, whereas an interface has none.

`AbstractAuditedEntity` was extracted on merit rather than for line count: both timestamp columns are
`not null`, so an entity that half-copied the callback would fail on insert instead of degrading
quietly. `AbstractEntity` was extracted because the same `@Id` block appeared verbatim in five
entities and SonarQube's duplication threshold said so.

`role/RoleResolver` is a `@Component` shared by `user` and `group`: both need a list of role ids
resolved to entities, preserving the caller's order, de-duplicating repeats, and reporting a **404
naming the missing id** rather than the whole batch. It carries no `@Transactional` because it always
runs inside the caller's transaction.

## 2.6 Request flow — `POST /api/products`

```mermaid
sequenceDiagram
    participant C as Client
    participant F as Security filter chain
    participant D as DatabaseUserDetailsService
    participant P as ProductController
    participant S as ProductService
    participant R as Repositories
    participant H as ApiExceptionHandler

    C->>F: POST /api/products<br/>Authorization: Basic …
    F->>D: loadUserByUsername("editor")
    D->>R: findByUsername (EntityGraph: roles, roles.permissions)
    R-->>D: User
    D-->>F: SecurityUser with derived authorities
    alt lacks product:write
        F-->>C: 403, empty body
    else authorized
        F->>P: dispatch
        P->>P: @Valid ProductRequest (Bean Validation)
        alt validation fails
            P->>H: MethodArgumentNotValidException
            H-->>C: 400 problem document + errors map
        else valid
            P->>S: create(request)
            S->>R: existsBySku → ConflictException(409) if taken
            S->>R: categories.findById → NotFoundException(404) if absent
            S->>R: save(new Product(...))
            S-->>P: ProductResponse (mapped inside the transaction)
            P-->>C: 201 + Location + body
        end
    end
```

Two properties of this flow are design decisions rather than accidents:

- **A denial is answered by the filter chain**, in the same place that answers an authentication
  failure, instead of surfacing as an exception from inside a service transaction. That is why
  authorization is URL-level in `SecurityConfig` and not `@PreAuthorize` on methods.
- **Mapping happens inside the transaction.** With `spring.jpa.open-in-view=false`, a lazily-loaded
  association touched during serialization would fail; flattening `category` to `categoryId` and
  `categoryName` in `ProductResponse.from` closes that hole and saves the client a round trip.

## 2.7 Console architecture

```mermaid
graph LR
    B[Browser] -->|"UIDL over the session"| V[Vaadin view<br/>CategoryView extends CrudView]
    V --> AC[ApiClient]
    AC -->|"Basic: ui-service"| API[(api REST)]
    LV[LoginView] --> USR[UiSecurityConfig chain]
    USR --> AAP[ApiAuthenticationProvider]
    AAP -->|"Basic: the operator's own credentials"| API
```

| Component | Role |
| --- | --- |
| `CrudView<T>` | The reusable screen: searchable grid, toolbar, one dialog shared by create and edit, delete confirmation, and a "select a row first" guard on both Edit and Delete. Subclasses supply columns, identity, description and form. |
| `CategoryView` | The only concrete model screen so far. `@Route("categories")`, `@RolesAllowed("ADMIN")`. |
| `MainLayout` | Navigation shell — a plain `RouterLayout`, not `AppLayout`, because there is no drawer machinery to justify or to cover. |
| `ApiClient` | The single path to the REST API: base URL, default Basic header, one error→exception mapping, `findAll`/`create`/`update`/`delete`/`authenticate`. |
| `ApiProperties` | `@ConfigurationProperties("app.api")` record: `baseUrl`, `username`, `password`. |
| `ApiPage<T>` | Local model of the `{"content":[…],"page":{…}}` envelope. |
| `ApiCallException` | Carries the HTTP status and the raw response body. |
| `ApiAuthenticationProvider` | Verifies a login against `GET /api/me` and returns a token whose authorities came from the API. |

Detail and the two coverage-driven constraints on how a view may be written:
[07-ui-console-design](07-ui-console-design.md).

## 2.8 Dependency rules to preserve

1. **Never add an inverse collection across a package boundary.** `Category` has no `products`,
   `Customer` has no `orders`, `Product` has no `orderItems`, `Role` has no `users`, `Permission` has
   no `roles`, `Role` has no `groups`. Adding one creates a package cycle and breaks the rule that
   only the owning side of an association is mapped. **Within** a package the rule has nothing to bite
   on, and is deliberately not applied: `Product` ↔ `ProductSku` and `Order` ↔ `OrderItem` are mapped
   on both sides, because the parent needs the collection to cascade and the child needs the
   back-reference for `mappedBy` to resolve.
2. **Never let an entity leave a service.** Controllers receive and return records only.
3. **Never let `ui` depend on `api`.** Not for convenience, not for a single record.
4. **`security` may depend on `user`; `user` may not depend on `security`.** The `PasswordEncoder`
   `UserService` injects is a Spring Security *crypto* type, which is the accepted exception — it is a
   library interface, not the `security` package.
5. **Cross-aggregate reads go through the other aggregate's repository**, injected into the service
   (`ProductService` takes `CategoryRepository`; `OrderService` takes both `CustomerRepository` and
   `ProductRepository`). There is no facade layer above the aggregates, and adding one is not planned.
   This is also why the dependency runs `order` → `product` and never the reverse: an order line knows
   its product, but a product does not know its order lines.

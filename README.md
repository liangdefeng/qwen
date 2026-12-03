# data-model-api

A Java 25 / Spring Boot 4 service that defines JPA data models and exposes them over a REST API.
It ships with a small but complete example domain — `Category` (one) to `Product` (many) — that
demonstrates the full pattern end to end: entity, repository, service, DTO, controller, validation,
error handling and tests. Replace those two entities with your own to build out the real model.

Every endpoint is protected by **role-based access control**: a `User` ↔ `Role` ↔ `Permission`
model, authenticated over HTTP Basic against BCrypt hashes in the database, and authorized per
endpoint by the permission names a caller's roles grant. See [Access control](#access-control).

## Stack

| Component        | Version            |
| ---------------- | ------------------ |
| Java             | 25 (built with `--release 25`) |
| Spring Boot      | 4.1.3              |
| Spring Framework | 7.0.11             |
| Spring Security  | 7.1.3              |
| Spring Data JPA  | 4.1.3              |
| Hibernate        | 7.4.15.Final       |
| Jackson          | 3.1.8              |
| H2               | 2.4.240            |
| PostgreSQL (tests) | 18-alpine, via Testcontainers 2.0.5 |
| Tomcat (embedded)| 11.0.27            |
| JUnit Jupiter    | 6.0.3              |
| Maven            | 3.10.0 (via wrapper) |

No system-wide Maven or Java toolchain install is required beyond a JDK 25 — `./mvnw` downloads
Maven on first use.

## Build and run

Two independently deployable applications live in one Maven reactor. They share no code:

| Module | What it is | Default port |
| ------ | ---------- | ------------ |
| `api`  | JPA models over REST, stateless HTTP Basic. No Vaadin, no UI. | 8080 |
| `ui`   | Vaadin Flow console. No database, no JPA — a pure HTTP client of `api`. | 8081 |

```bash
./mvnw clean verify                                           # build both: tests + 100% coverage gate, per module
./mvnw test                                                   # 269 api tests + 28 ui tests
./mvnw -pl api test -Dtest=ProductApiTest                     # run a single test class
./mvnw clean package -DskipTests                              # api/target/api-*.jar and ui/target/ui-*.jar

# Run the API (on 8081 here, because 8080 is taken — see below)
./mvnw -pl api spring-boot:run -Dspring-boot.run.arguments=--server.port=8081
./mvnw -pl api spring-boot:run -Dspring-boot.run.profiles=local   # same, with SQL logging

# Run the console, pointed at wherever the API actually is
./mvnw -pl ui spring-boot:run \
    -Dspring-boot.run.arguments="--server.port=8082 --app.api.base-url=http://localhost:8081"

java -jar api/target/api-0.0.1-SNAPSHOT.jar --server.port=8081
java -jar ui/target/ui-0.0.1-SNAPSHOT.jar --server.port=8082 --app.api.base-url=http://localhost:8081
```

**Start `api` first.** The console has no user store of its own: it authenticates every login
against `GET /api/me`, so it cannot log anyone in while the API is down.

> **Port 8080 is already taken on this machine** by an unrelated Tomcat service. That is why the
> examples above move the API to 8081 — and why the console then needs a matching
> `--app.api.base-url`, since its default points at 8080.

Configuration lives in `api/src/main/resources/application.yml` and
`ui/src/main/resources/application.yml`. The `local` profile (`application-local.yml`) only adds
developer diagnostics — formatted SQL and `DEBUG` logging for `com.example.datamodel` — so the API is
fully runnable with no profile at all.

Request handling runs on **virtual threads** (`spring.threads.virtual.enabled=true`) in both modules,
which suits the blocking JDBC workload in `api` and the blocking HTTP calls in `ui`. Verified by the
request threads being named `tomcat-handler-N` rather than Tomcat's platform-thread
`http-nio-<port>-exec-N`.

The API's database is in-memory H2: the schema is generated from the entity annotations on every
start (`ddl-auto=create-drop`) and re-seeded from `api/src/main/resources/data.sql`, giving
3 categories, 7 products, 12 permissions, 3 roles, 3 groups and 4 users to work with immediately.
Nothing survives a restart. To keep data between runs, point `spring.datasource.url` at
`jdbc:h2:file:./data/datamodel`; for a real database, change that URL and add the matching driver
dependency.

### Development accounts

`data.sql` seeds four accounts. **Rotate or delete them before this configuration reaches anywhere
that matters** — the hashes are committed, and so is the plaintext they correspond to.

| Username     | Password              | Role               | Can do |
| ------------ | --------------------- | ------------------ | ------ |
| `admin`      | `admin-password`      | `ADMIN`            | everything, including user and role administration |
| `editor`     | `editor-password`     | `CATALOGUE_EDITOR` | read and write categories, products, customers and orders |
| `viewer`     | `viewer-password`     | `READER`           | read categories, products, customers and orders — no writes |
| `ui-service` | `ui-service-password` | `ADMIN`            | **not a person** — the account the console uses for its data calls |

Log in to the console with any of the three human accounts. It verifies the password against the API
and then discards it, so no plaintext is ever held in the session; the data calls that follow go out
as `ui-service`. That is why `@RolesAllowed` on each view is what actually decides what a logged-in
user may open — the API only ever sees the service account.

```bash
curl -s -u viewer:viewer-password http://localhost:8081/api/products   # 200
curl -s -u viewer:viewer-password http://localhost:8081/api/me         # 200, your own authorities
curl -s -u viewer:viewer-password -X POST http://localhost:8081/api/products \
     -H 'Content-Type: application/json' -d '{...}'                    # 403
```

The H2 web console is enabled at `/h2-console` (JDBC URL `jdbc:h2:mem:datamodel`, user `sa`, empty
password). It is explicitly `permitAll` in `SecurityConfig`, because Boot 4.1.3 registers no
`SecurityFilterChain` of its own for the console; that exemption, plus disabled CSRF and
`frameOptions(SAME_ORIGIN)`, is what keeps it working. Close it off before deploying.

## Data model

```
Catalogue:       Category 1 ────< N Product 1 ────< N ProductSku

Orders:          Customer 1 ────< N Order 1 ────< N OrderItem >──── 1 Product

Access control:  User  N >────< N Role  N >────< N Permission
                 Group N >────< N Role
```

A group bundles roles, many-to-many in both directions: a group holds several roles, and one role
can belong to several groups.

Every entity extends `AbstractEntity`, which supplies the `id` column; `Product`, `User` and `Order`
extend `AbstractAuditedEntity`, which adds `created_at`/`updated_at` and the `@PrePersist`/`@PreUpdate`
callbacks. An order's `created_at` therefore *is* its placement time — `@PrePersist` fires exactly
when the order comes into being, so there is no second column to keep in step with it. Both
superclasses live in `com.example.datamodel.persistence` and are `@MappedSuperclass`, so the
generated schema is unchanged — the column names, types and constraints in the tables below were
re-verified by dumping Hibernate's DDL script after the refactor.

**`categories`**

| Column      | Type         | Constraints            |
| ----------- | ------------ | ---------------------- |
| `id`        | `BIGINT`     | PK, identity           |
| `name`      | `VARCHAR(100)` | not null, unique     |
| `description` | `VARCHAR(500)` |                     |

**`products`**

| Column            | Type           | Constraints                          |
| ----------------- | -------------- | ------------------------------------ |
| `id`              | `BIGINT`       | PK, identity                         |
| `name`            | `VARCHAR(200)` | not null                             |
| `description`     | `VARCHAR(1000)`|                                      |
| `price`           | `DECIMAL(12,2)`| not null                             |
| `quantity_in_stock` | `INT`        | not null                             |
| `category_id`     | `BIGINT`       | not null, FK → `categories(id)`      |
| `created_at`      | `TIMESTAMP`    | not null, set on insert              |
| `updated_at`      | `TIMESTAMP`    | not null, set on insert and update   |

**`product_skus`** — a product carries one or more SKUs

| Column        | Type          | Constraints                      |
| ------------- | ------------- | -------------------------------- |
| `id`          | `BIGINT`      | PK, identity                     |
| `code`        | `VARCHAR(64)` | not null, **unique**             |
| `product_id`  | `BIGINT`      | not null, FK → `products(id)`    |

`Product.category` is mapped on the owning side only, and `Category` deliberately holds no
collection of products, which keeps the `category` and `product` packages free of a dependency
cycle. `Product` ↔ `ProductSku` **is** mapped on both sides: they share a package, so there is no
cycle to create, and the parent needs the collection to cascade while the child needs the
back-reference for `mappedBy` to resolve. The uniqueness guarantee the old `products.sku` column
gave moved to `product_skus.code` rather than being relaxed — it is still global, not per-product.

### Order tables

**`customers`**

| Column             | Type           | Constraints                    |
| ------------------ | -------------- | ------------------------------ |
| `id`               | `BIGINT`       | PK, identity                   |
| `name`             | `VARCHAR(200)` | not null                       |
| `email`            | `VARCHAR(255)` | not null, **unique**           |
| `shipping_address` | `VARCHAR(500)` |                                |

`Customer` is separate from `User` on purpose. A user is an authentication principal carrying
roles, permissions and a BCrypt hash; a customer is domain data with a delivery address. Merging
them would put customer records behind `user:read` and hand every customer a login.

**`orders`**

| Column        | Type          | Constraints                          |
| ------------- | ------------- | ------------------------------------ |
| `id`          | `BIGINT`      | PK, identity                         |
| `customer_id` | `BIGINT`      | not null, FK → `customers(id)`       |
| `status`      | `VARCHAR(20)` | not null — `PENDING`/`PAID`/`SHIPPED`/`CANCELLED` |
| `created_at`  | `TIMESTAMP`   | not null, set on insert — the placement time |
| `updated_at`  | `TIMESTAMP`   | not null, set on insert and update   |

The table is `orders` because `order` is reserved in SQL. The entity name `Order` itself parses fine
in HQL, which was checked rather than assumed.

**`order_items`**

| Column       | Type            | Constraints                      |
| ------------ | --------------- | -------------------------------- |
| `id`         | `BIGINT`        | PK, identity                     |
| `order_id`   | `BIGINT`        | not null, FK → `orders(id)`      |
| `product_id` | `BIGINT`        | not null, FK → `products(id)`    |
| `quantity`   | `INT`           | not null                         |
| `unit_price` | `DECIMAL(12,2)` | not null — snapshot at placement |

`unit_price` is copied from the product when the order is placed, not read live. Without that,
repricing a product would silently rewrite the value of every historical order containing it. There
is no `total` column: the order total is derived from its lines, so it cannot disagree with them.

### Access-control tables

**`users`**

| Column          | Type           | Constraints                       |
| --------------- | -------------- | --------------------------------- |
| `id`            | `BIGINT`       | PK, identity                      |
| `username`      | `VARCHAR(100)` | not null, unique                  |
| `password_hash` | `VARCHAR(100)` | not null — BCrypt output, never plaintext |
| `enabled`       | `BOOLEAN`      | not null                          |
| `created_at`    | `TIMESTAMP`    | not null, set on insert           |
| `updated_at`    | `TIMESTAMP`    | not null, set on insert and update |

**`roles`**

| Column        | Type          | Constraints            |
| ------------- | ------------- | ---------------------- |
| `id`          | `BIGINT`      | PK, identity           |
| `name`        | `VARCHAR(50)` | not null, unique       |
| `description` | `VARCHAR(500)`|                        |

**`permissions`**

| Column        | Type            | Constraints            |
| ------------- | --------------- | ---------------------- |
| `id`          | `BIGINT`        | PK, identity           |
| `name`        | `VARCHAR(100)`  | not null, unique — `resource:action` |
| `description` | `VARCHAR(500)`  |                        |

**`user_roles`** and **`role_permissions`** are the two join tables, each a pair of non-null foreign
keys. Both `@ManyToMany` associations are mapped on one side only — `User.roles` and
`Role.permissions` — and neither `Role` nor `Permission` holds an inverse collection, for the same
reason `Category` holds no products: it keeps the package dependency graph acyclic
(`user` → `role` → `permission`).

## API

All responses are JSON. List endpoints return a Spring Data `PagedModel`:

```json
{ "content": [ ... ], "page": { "size": 20, "number": 0, "totalElements": 7, "totalPages": 1 } }
```

Paging and sorting use the standard query parameters: `page` (0-based), `size`, `sort=property,asc|desc`.

The whole surface is also described by a checked-in **OpenAPI 3.1** document,
[`swagger/openapi.yaml`](swagger/openapi.yaml): 13 paths, 31 operations, the HTTP Basic security
scheme, and the error responses each operation can return. It is generated rather than hand-written,
and the build carries **no** OpenAPI dependency — see [`swagger/README.md`](swagger/README.md) for how
it was produced, what each part came from, and how to regenerate it.

### Authentication and authorization

Every `/api/**` endpoint requires authentication. The scheme is **stateless HTTP Basic**: send
`Authorization: Basic base64(username:password)` on each request. There is no session, no cookie and
no CSRF token — `SecurityConfig` sets `SessionCreationPolicy.STATELESS` and disables CSRF, which is
safe precisely because nothing is stored between requests.

Credentials are checked against the `users` table by `DatabaseUserDetailsService`, which compares
the supplied password to the stored **BCrypt** hash. A disabled account is rejected before its
password is even compared.

Once authenticated, a caller's authorities are the union of everything their roles grant: each
permission name as-is (`product:write`) and each role name with a `ROLE_` prefix (`ROLE_ADMIN`).
Duplicate permissions collapse. `SecurityConfig` then requires a specific permission per endpoint:

| Request | Required permission |
| ------- | ------------------- |
| `GET /api/categories`, `GET /api/categories/{id}` | `category:read` |
| any other `/api/categories/**` | `category:write` |
| `GET /api/products`, `GET /api/products/{id}` | `product:read` |
| any other `/api/products/**` | `product:write` |
| `GET /api/customers`, `GET /api/customers/{id}` | `customer:read` |
| any other `/api/customers/**` | `customer:write` |
| `GET /api/orders`, `GET /api/orders/{id}` | `order:read` |
| any other `/api/orders/**` — including `PUT /api/orders/{id}/status` | `order:write` |
| `GET /api/permissions`, `GET /api/permissions/{id}` | `permission:read` |
| any other `/api/permissions/**` | `permission:write` |
| `GET /api/roles`, `GET /api/roles/{id}` | `role:read` |
| any other `/api/roles/**` | `role:write` |
| `GET /api/groups`, `GET /api/groups/{id}` | `group:read` |
| any other `/api/groups/**` | `group:write` |
| `GET /api/users`, `GET /api/users/{id}` | `user:read` |
| any other `/api/users/**` | `user:write` |
| `GET /api/me` | none — authenticated only, so any caller can discover their own authorities |
| `/h2-console/**` | none (`permitAll`) |
| anything else | authenticated |

The `GET` rule is declared before the catch-all `/**` rule for each resource, and Spring Security
applies the first match — that ordering is what separates reads from writes.

Failures return **401** (missing or bad credentials, with a `WWW-Authenticate: Basic` challenge) or
**403** (authenticated but lacking the permission). Note these two come from the security filter
chain with an empty body, not from `ApiExceptionHandler` — see [Notes](#notes).

### Categories

| Method | Path                | Success | Notes |
| ------ | ------------------- | ------- | ----- |
| GET    | `/api/categories`   | 200     | paged, sorted by `name` by default |
| GET    | `/api/categories/{id}` | 200  | |
| POST   | `/api/categories`   | 201     | `Location` header points at the new resource |
| PUT    | `/api/categories/{id}` | 200  | full replacement |
| DELETE | `/api/categories/{id}` | 204  | 409 if products still reference it |

### Products

| Method | Path                | Success | Notes |
| ------ | ------------------- | ------- | ----- |
| GET    | `/api/products`     | 200     | paged; optional `?categoryId=` filter |
| GET    | `/api/products/{id}`| 200     | |
| POST   | `/api/products`     | 201     | `Location` header points at the new resource; `skus` must be a non-empty list |
| PUT    | `/api/products/{id}`| 200     | can move the product to another category; **replaces the whole SKU set** |
| DELETE | `/api/products/{id}`| 204     | cascades to the product's SKUs; 409 if order lines still reference it |

A product carries one or more SKUs, and each code is globally unique — a 409 names the offending
code. Sending the same code twice in one request is also a 409 rather than being left to the
database constraint, so the message is readable.

### Customers

| Method | Path                 | Success | Notes |
| ------ | -------------------- | ------- | ----- |
| GET    | `/api/customers`     | 200     | paged, sorted by `name`; optional `?search=` matches name **or** email |
| GET    | `/api/customers/{id}`| 200     | |
| POST   | `/api/customers`     | 201     | `Location` header points at the new resource; 409 if the email is taken |
| PUT    | `/api/customers/{id}`| 200     | full replacement |
| DELETE | `/api/customers/{id}`| 204     | 409 if orders still reference it |

### Orders

| Method | Path                        | Success | Notes |
| ------ | --------------------------- | ------- | ----- |
| GET    | `/api/orders`               | 200     | paged, **newest first**; optional `?customerId=` filter |
| GET    | `/api/orders/{id}`          | 200     | includes every line with its snapshot price and subtotal |
| POST   | `/api/orders`               | 201     | places the order: validates stock, decrements it, snapshots prices |
| PUT    | `/api/orders/{id}/status`   | 200     | moves the order between states; 409 on an illegal move |
| DELETE | `/api/orders/{id}`          | 204     | **only** a `CANCELLED` order; 409 otherwise |

There is no general `PUT /api/orders/{id}`: an order's lines and prices are fixed at placement, so
status is the only thing that legitimately changes. A client cannot supply a price either —
`OrderItemRequest` has no `unitPrice` field, and a smuggled one is ignored.

Legal moves are `PENDING → PAID`, `PENDING → CANCELLED`, `PAID → SHIPPED`, `PAID → CANCELLED`.
`SHIPPED` and `CANCELLED` are terminal. Cancelling is the only move that touches inventory: it gives
the reserved stock back, once. Placing an order that cannot be fulfilled returns 409 naming the
product, the quantity requested and the quantity available, and rolls back every decrement already
applied to earlier lines of the same request.

### Users

| Method | Path             | Success | Notes |
| ------ | ---------------- | ------- | ----- |
| GET    | `/api/users`     | 200     | paged, sorted by `username` by default |
| GET    | `/api/users/{id}`| 200     | |
| POST   | `/api/users`     | 201     | `password` required; stored as a BCrypt hash |
| PUT    | `/api/users/{id}`| 200     | full replacement; omit `password` to keep the existing hash |
| DELETE | `/api/users/{id}`| 204     | |

### Roles

| Method | Path             | Success | Notes |
| ------ | ---------------- | ------- | ----- |
| GET    | `/api/roles`     | 200     | paged, sorted by `name` by default |
| GET    | `/api/roles/{id}`| 200     | |
| POST   | `/api/roles`     | 201     | `permissionIds` required (may be empty) |
| PUT    | `/api/roles/{id}`| 200     | replaces the whole permission set |
| DELETE | `/api/roles/{id}`| 204     | 409 if users still hold the role |

### Permissions

| Method | Path                  | Success | Notes |
| ------ | --------------------- | ------- | ----- |
| GET    | `/api/permissions`    | 200     | paged, sorted by `name` by default |
| GET    | `/api/permissions/{id}`| 200    | |
| POST   | `/api/permissions`    | 201     | |
| PUT    | `/api/permissions/{id}`| 200    | |
| DELETE | `/api/permissions/{id}`| 204    | 409 if roles still grant it |

### Groups

| Method | Path              | Success | Notes |
| ------ | ----------------- | ------- | ----- |
| GET    | `/api/groups`     | 200     | paged, sorted by `name` by default |
| GET    | `/api/groups/{id}`| 200     | |
| POST   | `/api/groups`     | 201     | `roleIds` required (may be empty) |
| PUT    | `/api/groups/{id}`| 200     | replaces the whole role set |
| DELETE | `/api/groups/{id}`| 204     | unlinks its roles; never deletes them |

### Me

| Method | Path        | Success | Notes |
| ------ | ----------- | ------- | ----- |
| GET    | `/api/me`   | 200     | the caller's username and authorities; authentication required, no permission |

`/api/me` exists for the console, which has no database and so cannot look a user up. It is also a
convenient `curl -u viewer:viewer-password …/api/me` sanity check on what any account can actually do.

Request bodies:

```json
// POST/PUT /api/categories
{ "name": "Hardware", "description": "Physical devices" }

// POST/PUT /api/products  (on PUT, `skus` replaces the whole set)
{ "skus": ["HW-0001", "HW-0001-B"], "name": "Mechanical Keyboard", "description": "Tenkeyless",
  "price": 89.99, "quantityInStock": 42, "categoryId": 1 }

// POST/PUT /api/customers
{ "name": "Ada Lovelace", "email": "ada@example.com",
  "shippingAddress": "12 Analytical Way, London" }

// POST /api/orders  (no prices here: they are snapshotted from the products server-side)
{ "customerId": 1, "items": [ { "productId": 1, "quantity": 2 }, { "productId": 6, "quantity": 3 } ] }

// PUT /api/orders/{id}/status
{ "status": "PAID" }

// POST /api/permissions
{ "name": "product:read", "description": "Read products" }

// POST /api/roles
{ "name": "CATALOGUE_EDITOR", "description": "Maintains the catalogue",
  "permissionIds": [1, 2, 3, 4] }

// POST /api/users  (password required)
{ "username": "editor", "password": "editor-password", "enabled": true, "roleIds": [2] }

// PUT /api/users/{id}  (password omitted = keep the existing hash)
{ "username": "editor", "enabled": false, "roleIds": [2] }
```

Passwords must be 8–72 characters. The upper bound is BCrypt's own: it silently ignores everything
past the first 72 bytes, so the limit is enforced at the boundary rather than quietly truncating.
The plaintext is hashed in `UserService` and never stored, logged or returned.

Product responses flatten the category to `categoryId` and `categoryName`, and carry their SKUs as a
sorted array, so clients need no second round trip:

```json
{ "id": 1, "skus": ["HW-0001", "HW-0001-B"], "name": "Mechanical Keyboard",
  "description": "Tenkeyless layout", "price": 89.99, "quantityInStock": 42,
  "categoryId": 1, "categoryName": "Hardware",
  "createdAt": "2026-11-14T15:15:11.127829Z", "updatedAt": "2026-11-14T15:15:11.127829Z" }
```

An order response carries its lines with the price each was placed at, plus a derived total:

```json
{ "id": 1, "customerId": 1, "customerName": "Ada Lovelace", "status": "PAID",
  "items": [
    { "productId": 1, "productName": "Mechanical Keyboard", "quantity": 2,
      "unitPrice": 89.99, "lineTotal": 179.98 },
    { "productId": 6, "productName": "USB-C Cable 2m", "quantity": 3,
      "unitPrice": 19.99, "lineTotal": 59.97 } ],
  "total": 239.95,
  "createdAt": "2026-12-03T14:50:11.462178Z", "updatedAt": "2026-12-03T14:50:11.462178Z" }
```

User and role responses flatten their associations to names, and a user response has no password
field at all:

```json
{ "id": 2, "username": "editor", "enabled": true, "roles": ["CATALOGUE_EDITOR"],
  "createdAt": "2026-11-21T13:16:52.984927Z", "updatedAt": "2026-11-21T13:16:52.984927Z" }

{ "id": 2, "name": "CATALOGUE_EDITOR", "description": "Maintains the catalogue",
  "permissions": ["category:read", "category:write", "product:read", "product:write"] }
```

### Quick tour

```bash
B=http://localhost:8081
A='-u admin:admin-password'        # ADMIN
V='-u viewer:viewer-password'      # READER

curl -s "$B/api/categories"                                  # 401 — no credentials
curl -s $V "$B/api/products?categoryId=1&size=5"             # 200
curl -s $V -X POST "$B/api/categories" \
     -H 'Content-Type: application/json' \
     -d '{"name":"Furniture","description":"Desks"}'         # 403 — no category:write
curl -s $A -X POST "$B/api/categories" \
     -H 'Content-Type: application/json' \
     -d '{"name":"Furniture","description":"Desks"}'         # 201
curl -s $A -X DELETE "$B/api/categories/1"                   # 409 while products reference it
curl -s $A "$B/api/users"                                    # 200, admin-only
```

### Errors

Every error the application raises is an RFC 9457 problem document, produced by `ApiExceptionHandler`:

| Status | Cause |
| ------ | ----- |
| 400 | Bean Validation failure — the body adds an `errors` object keyed by field |
| 404 | No row matches the id, or a referenced category, permission or role does not exist |
| 409 | Duplicate `Category.name`, `ProductSku.code`, `Customer.email`, `Permission.name`, `Role.name`, `Group.name` or `User.username`; a delete that violates a foreign key; insufficient stock when placing an order; an illegal order status transition; or deleting an order that is not `CANCELLED` |

```json
{ "title": "Bad Request", "status": 400, "detail": "One or more request fields are invalid.",
  "instance": "/api/categories", "errors": { "name": "must not be blank" } }
```

**401 and 403 are the exception.** They are produced by the security filter chain, which runs before
the DispatcherServlet, so they never reach `ApiExceptionHandler` and carry an empty body (401 adds a
`WWW-Authenticate: Basic` challenge). Making them problem documents too would mean a custom
`AuthenticationEntryPoint` and `AccessDeniedHandler` — a deliberate follow-up rather than something
this change silently half-does.

## Project layout

```
pom.xml                   # parent: packaging=pom, modules api + ui, shared plugin config
│
├── api/                  # REST application — JPA, security, no Vaadin
│   └── src/main/java/com/example/datamodel/
│       ├── DataModelApiApplication.java
│       ├── api/              # cross-cutting web concerns
│       │   ├── ApiExceptionHandler.java
│       │   ├── ConflictException.java
│       │   ├── NotFoundException.java
│       │   └── Search.java           shared LIKE-pattern helper (an interface: a utility
│       │                             class would get a private ctor JaCoCo counts as uncoverable)
│       ├── persistence/      # cross-cutting JPA concerns
│       │   ├── AbstractEntity.java          @MappedSuperclass: id + identity generation
│       │   └── AbstractAuditedEntity.java   @MappedSuperclass: createdAt/updatedAt + callbacks
│       ├── category/         # one package per aggregate
│       │   ├── Category.java         entity
│       │   ├── CategoryRepository.java
│       │   ├── CategoryService.java
│       │   ├── CategoryController.java
│       │   ├── CategoryRequest.java   validated request record
│       │   └── CategoryResponse.java  response record
│       ├── product/          # same shape, plus ProductSku + ProductSkuRepository (8 files)
│       ├── customer/         # same six-part shape
│       ├── order/            # Order + OrderItem entities and a second request record (9 files)
│       ├── permission/       # same six-part shape
│       ├── role/             # same shape; owns role_permissions, plus RoleResolver
│       ├── group/            # same shape; owns group_roles
│       ├── user/             # same shape, split request DTOs (create requires a password)
│       │   ├── User.java
│       │   ├── UserRepository.java
│       │   ├── UserService.java       BCrypt hashing happens here
│       │   ├── UserController.java
│       │   ├── UserCreateRequest.java
│       │   ├── UserUpdateRequest.java
│       │   └── UserResponse.java      no password field
│       ├── me/               # GET /api/me — who am I, and what may I do
│       │   ├── MeController.java
│       │   └── MeResponse.java
│       └── security/
│           ├── SecurityConfig.java             single chain: URL → permission matrix, PasswordEncoder
│           ├── DatabaseUserDetailsService.java loads a user by username for authentication
│           └── SecurityUser.java               User ↔ Spring Security UserDetails adapter
│
│   src/main/resources/  application.yml, application-local.yml, data.sql
│   src/test/resources/  application-test.yml   # 'test' profile: skips seed data
│
└── ui/                   # Vaadin Flow console — no database, no JPA, HTTP client only
    └── src/main/java/com/example/datamodel/ui/
        ├── UiApplication.java
        ├── HomeView.java  LoginView.java  MainLayout.java
        ├── CrudView.java         # searchable grid + toolbar + create/edit dialog + delete confirm
        ├── CategoryView.java     # the first concrete screen; @RolesAllowed("ADMIN")
        ├── api/                  # the only path to the REST API
        │   ├── ApiClient.java        RestClient wrapper: Basic auth, paging, error mapping
        │   ├── ApiProperties.java    app.api.* — base URL and service account
        │   ├── ApiPage.java          the {"content":[…],"page":{…}} envelope
        │   ├── ApiCallException.java carries the API's problem detail
        │   └── UiClientConfig.java   RestClient.Builder bean (Boot 4 does not auto-configure one)
        ├── dto/                  # this module's OWN copies of the wire records
        │   ├── CategoryRequest.java  CategoryResponse.java  MeResponse.java
        └── security/
            ├── UiSecurityConfig.java          one session-based chain, Vaadin login view
            └── ApiAuthenticationProvider.java verifies credentials against GET /api/me

    src/main/resources/  application.yml        # server.port 8081, app.api.base-url
    src/main/frontend/generated/                 # Vaadin's own bundle — generated, gitignored
```

At the repository root, `swagger/openapi.yaml` holds the generated OpenAPI 3.1 contract for the `api`
module, and `swagger/README.md` records how it was produced and how to regenerate it. Neither is part
of the build.

`ui` does **not** depend on `api`. Sharing the jar would put Hibernate and the entities on the
console's classpath, which is what running separately is meant to avoid; the price is that `ui/dto`
duplicates the wire records and the two must be kept in step by hand.

Each layer in `api` has one job: controllers translate HTTP, services own transactions and business
rules, repositories own queries, and records carry data across the boundary. Entities never leave the
service layer — they are mapped to response records inside the transaction, which is what makes
`spring.jpa.open-in-view=false` safe.

## Tests

297 tests across the two modules — **269 in `api`, 28 in `ui`** — in six tiers:

- **Service unit tests (111)** (`CategoryServiceTest`, `ProductServiceTest`, `CustomerServiceTest`,
  `OrderServiceTest`, `PermissionServiceTest`, `RoleServiceTest`, `RoleResolverTest`,
  `GroupServiceTest`, `UserServiceTest`) — plain Mockito, no Spring context, so they run in well
  under a second and pin down business rules: not-found and conflict paths, the category lookup being
  skipped when `categoryId` is unchanged, the flush that makes a foreign-key violation surface as a
  409, that an unknown role or permission id leaves the entity untouched, that `UserService` delegates
  hashing to `PasswordEncoder` rather than doing it itself, that omitting a password on update
  preserves the stored hash, that the same SKU sent twice in one request is rejected, and the whole
  order lifecycle — stock decrement, price snapshot, the transition table, and that two lines asking
  for the same product cannot between them oversell it. Named `shouldExpectedBehavior_whenCondition`.
- **API tests (118)** (`CategoryApiTest`, `ProductApiTest`, `CustomerApiTest`, `OrderApiTest`,
  `PermissionApiTest`, `RoleApiTest`, `GroupApiTest`, `UserApiTest`) — `@SpringBootTest` +
  `@AutoConfigureMockMvc` + `@Transactional`, asserting real HTTP status codes, `Location` headers,
  `PagedModel` JSON shape, the `?search=` filter and RFC 9457 error bodies. Each carries a
  class-level `@WithMockUser` granting only the authorities it needs, so the security filter chain
  stays **active** rather than being switched off. `UserApiTest` also asserts the response contains no
  password field and no BCrypt hash; `OrderApiTest` asserts that a `unitPrice` smuggled into the
  request body is ignored in favour of the product's own; and `ProductApiTest` asserts that deleting a
  product an order still references is a 409 rather than a 500 at commit time.
- **Repository slice tests (15)** (`ProductRepositoryTest`, `ProductSkuRepositoryTest`,
  `UserRepositoryTest`) — `@DataJpaTest` against an embedded database, covering the derived queries,
  paging, the `@PrePersist`/`@PreUpdate` timestamp callbacks, the database unique constraint behind
  the SKU pre-check, and — via `Hibernate.isInitialized` — that the `@EntityGraph` declarations really
  do load eagerly instead of fanning out into N+1. `ProductRepositoryTest` additionally asserts that a
  paged find still returns a full page when every row carries several SKUs, which is the regression
  guard for keeping the to-many out of the paged entity graphs.
- **Security test (16)** (`SecurityApiTest`) — the authentication and authorization matrix end to end
  through the real filter chain: 401 for missing, unknown, wrong-password and disabled credentials;
  403 for an authenticated caller without the permission; 200 with it; authority derivation and
  de-duplication across two roles sharing a permission; and the read/write split on the newer
  resources, where a `READER` may `GET /api/customers` but not `POST` to it.
- **Containerized integration test (7)** (`PostgresApiIntegrationTest`) — runs the whole API against a
  real PostgreSQL started by Testcontainers (`@ServiceConnection`), proving the JPA mapping,
  identity generation and foreign-key behaviour hold on a production-class database rather than only
  on H2. That includes the generated DDL for all three many-to-many join tables: one test round-trips
  `user → user_roles → role → role_permissions → permission` and `group → group_roles → role`, then
  authenticates through it. Another round-trips the whole order graph
  (`orders → order_items → products → categories`) including the `@Enumerated(STRING)` status column
  and the persisted stock decrement, which is the mapping most likely to be dialect-sensitive.
  Guarded by `@EnabledIf`, so it is **skipped, not failed**, when no container runtime is
  reachable — the build stays green either way.
- **UI client tests** (`ApiClientTest`, `ApiAuthenticationProviderTest`) — `MockRestServiceServer`
  and Mockito, no Spring context. They pin down what actually goes over the wire: the `Authorization`
  header, the `search` query parameter, request bodies, the paged envelope, and that a rejected login
  yields `BadCredentialsException` while retaining no plaintext password.
- **UI view tests** (`CategoryViewTest`, `HomeViewTest`, `LoginViewTest`, `MainLayoutTest`,
  `UiApplicationTests`) — Karibu Testing drives the views inside a mocked Vaadin session, so grids,
  dialogs, search and both API-failure paths are covered **without a browser or a frontend build**.
  This is what makes 100% coverage of Vaadin views reachable at all; see [Coverage](#coverage) for
  the two constraints it imposes on how a view may be written.

Tests activate the `test` profile, which sets `spring.sql.init.mode=never` so each test starts from
an empty database and creates only the rows it asserts on.

The container tier needs a Docker-API socket. This machine has rootless **Podman**, not Docker, so
`pom.xml` points Testcontainers at it: the `testcontainers.dockerHost` property defaults to
`unix://${env.XDG_RUNTIME_DIR}/podman/podman.sock` and surefire exports it as `DOCKER_HOST`.
`podman.socket` must be active (`systemctl --user start podman.socket`). Override with
`-Dtestcontainers.dockerHost=unix:///path/to/socket`.

### Coverage

JaCoCo 0.8.16 measures coverage and **the build enforces 100%** on instruction, branch, line,
method and class counters:

```bash
./mvnw verify     # runs the tests, then fails if any counter is below 100%
./mvnw test       # runs the tests and writes the report without enforcing
```

Each module reports to `<module>/target/site/jacoco/index.html` and the gate is applied **per
module**, so neither application can hide behind the other's coverage. Current status: **100% on
every counter, zero missed, in both** — `api` 3332 instructions / 86 branches / 60 classes, `ui` 884
instructions / 12 branches / 18 classes. Nothing is excluded — including `DataModelApiApplication.main`
and `UiApplication.main`, which each module's `shouldBootstrapApplication_whenMainIsInvoked`
exercises on a non-web context so it cannot disturb the other test contexts.

Two JaCoCo behaviours make this gate easier to hold than it looks:

- **Record accessors and generated `equals`/`hashCode`/`toString` are filtered out.** Only the
  canonical constructor and methods you write yourself (such as a `from(entity)` factory) are
  counted. Adding a DTO record is therefore cheap; adding an entity getter is not, because every
  accessor on an `@Entity` class *is* counted and must be reached by a test.
- **Lambdas are counted as separate synthetic methods.** A `() -> notFound(id)` supplier is only
  covered if some test actually takes that branch, and a `stream().filter(x -> …)` predicate is only
  covered if the stream has at least one element. This is why the resolution loops in `RoleService`
  and `UserService` are plain `for` loops rather than streams: their branches are reachable and
  testable without conjuring a non-empty stream.

The gate does **not** depend on the container tier: the H2-backed tiers reach 100% on their own, so
`./mvnw -pl api clean verify` passes identically with the PostgreSQL tests running (269 run,
0 skipped) and with them skipped for want of a runtime (269 run, 7 skipped) — same counters either
way: 3332/3332 instructions, 86/86 branches, 60/60 classes. Re-verified both ways on 2026-12-03.

### Static analysis (SonarQube)

`sonar-maven-plugin` is wired into the build but **not bound to any phase**, so ordinary builds are
unaffected. Run it explicitly against a SonarQube server:

```bash
./mvnw clean verify sonar:sonar -Dsonar.token=$SONAR_TOKEN
```

`verify` must come first — the scanner reads `target/site/jacoco/jacoco.xml` for coverage and reports
0% without it. `sonar.host.url`, `sonar.projectKey`, `sonar.java.source` and the JaCoCo report path
are properties in `pom.xml`; **the token is deliberately not**, so pass it on the command line or via
the `SONAR_TOKEN` environment variable.

Last run against SonarQube Community Build 26.11.0.134175 on 2026-12-02, after the 4.1.3 bump:

| Metric | Result |
| ------ | ------ |
| Reliability / Security / Maintainability / Security-review ratings | **A / A / A / A** |
| Bugs, vulnerabilities, code smells, security hotspots | **0 / 0 / 0 / 0** |
| Coverage | 100.0% |
| Duplicated lines | 2.3% overall — `api` 3.2%, `ui` 0.0% |
| Open issues | **0**, with 1 Accepted |

**The single finding is `java:S4502`** ("make sure disabling Spring Security's CSRF protection is
safe here"), severity CRITICAL, on the `csrf(AbstractHttpConfigurer::disable)` call at
`SecurityConfig.java:42`. It is **Accepted, not fixed**, and the justification is recorded both as a
comment above the call and as a comment on the issue. CSRF defends ambient authority — a session
cookie a browser replays automatically on a forged cross-site request. This API sets no cookie and
keeps no session, and every request carries its own HTTP Basic credentials that a cross-site request
cannot supply, so there is nothing for a token to protect.

That was **verified empirically on 2026-12-02 rather than assumed**: enabling CSRF on the API fails
**63 of 195 `api` tests**, every one a 403 where a success or a specific error was expected. It would
also break the Vaadin console's write path, because `ApiClient` issues `post`/`put`/`delete` carrying
no CSRF token — and the `ui` tests cannot catch that, since they mock the API with
`MockRestServiceServer`. Note the module where CSRF genuinely *does* apply is already protected:
session-based `ui` leaves it enabled via `VaadinSecurityConfigurer`. Revisit if cookie- or
session-based authentication is ever introduced.

> The acceptance was briefly lost. The SonarQube container was recreated on 2026-12-02 to obtain a
> scan token, and the marking lived in the old container's database — so for one scan the finding was
> open and the security rating read **D**. It has since been re-accepted and the rating is A again.
> `podman rm` *without* `-v` left the old data volume on disk, orphaned and unattached:
> `7f3ebe4a797bd3f4ff1ba5dcab1768915ef7e546294869031d8b1778728b9d7c` (`/opt/sonarqube/data`).
> Note also that `api` duplication (3.2%) sits above the 3% figure quoted for the project as a whole.

Two things were changed to get the earlier scans clean, both real improvements rather than
metric-chasing (the duplication percentages below were measured then, and differ from the current
2.3% because the module split changed what the scanner compares):

- `DataModelApiApplicationTests` had a test that called `main()` and asserted nothing (`java:S2699`).
  It now asserts the bootstrap does not throw, and `contextLoads()` asserts the security filter chain
  was actually assembled.
- The five entities duplicated their `@Id` block and, for `Product` and `User`, an identical
  `@PrePersist`/`@PreUpdate` timestamp pair. Those moved to `AbstractEntity` and
  `AbstractAuditedEntity` in `com.example.datamodel.persistence`, cutting duplicated lines from 94 to
  54 (4.7% → 2.7%) and the total instruction count from 2007 to 1982. The timestamp callback was the
  one worth extracting on merit alone: both columns are `not null`, so an entity that half-copied it
  would fail on insert rather than degrade quietly.

> Note on the quality gate: SonarQube's default "Sonar way" gate scores **new code**, and on a
> project's first analysis there is no baseline, so every `new_*` condition reads 0 and the gate
> passes trivially. The 2026-12-02 scan demonstrated this live: recreating the container made it a
> first analysis, and the gate returned `OK` while the *overall* security rating was D with one open
> CRITICAL vulnerability. Read the overall measures, not the badge.

## Vaadin console (`ui`)

A server-side **Vaadin Flow 25.3.7** application: every screen is Java, and no JavaScript or
TypeScript is written here. Vaadin's `prepare-frontend` serves the standard component set from its
**precompiled bundle**, so the build triggers **no Node, npm or Vite** step — verified by the absence
of `node_modules` and of any downloaded toolchain in `~/.vaadin` after a full build. The ~460 files
Vaadin writes to `ui/src/main/frontend/generated/` are its own client-side resources (Vaadin 25 does
bundle React for its router outlet); they are gitignored and excluded from the Sonar scan.

`CrudView` carries everything the model screens share — a searchable grid, a toolbar, one dialog for
create and edit, a delete confirmation, and a "select a row first" guard on both Edit and Delete —
and each concrete view supplies only its columns, its identity and its form. The Edit guard matters
more than it looks: `openEditor(null)` *is* the create path, so without it an Edit click on an empty
selection silently opens a "New" dialog and POSTs a row. `CategoryView` is the first; Product, User,
Role, Permission and Group follow the same pattern.

Two constraints shape `CrudView`, both because of the 100% coverage gate:

- Columns are declared with **method references** (`CategoryResponse::name`), which compile to a
  direct method handle and so add no synthetic method for JaCoCo to require a test for. Lambdas would.
- Row actions live on the **toolbar**, not in a per-row `ComponentRenderer`, whose lambda only runs
  when a real browser renders the row. Dialog buttons sit in the dialog *body* rather than its footer,
  because the footer is not a `Component` parent and is invisible to a headless component-tree walk.

Access is `@RolesAllowed` per view, and that is load-bearing rather than decorative: data calls go out
under the shared `ui-service` account, so the annotation is the only thing distinguishing one
logged-in user from another. Vaadin 25 uses the `jakarta.annotation.security` annotations — its own
`@PermitAll`/`@RolesAllowed` were removed — and it has no `VaadinWebSecurity`; the replacement is
`http.with(VaadinSecurityConfigurer.vaadin(), v -> v.loginView(LoginView.class))`.

> **Not yet verified:** that `@RolesAllowed` actually denies a `READER` at runtime. Vaadin serves the
> same bootstrap HTML to every authenticated caller and applies navigation access control during the
> UIDL round-trip, so `curl` cannot observe the denial. It needs a Karibu test that logs in a
> READER-only principal with `MockVaadin.login(...)`.

## Notes

- `com.example.datamodel` is a placeholder base package from Spring Initializr. Rename it project-wide
  (and `groupId`/`artifactId` in `pom.xml`) before this becomes anything real.
- The schema is generated from annotations, which is fine for development but not for production
  migrations. Add Flyway or Liquibase before deploying anywhere with data you care about.
- Uniqueness of `Category.name`, `ProductSku.code`, `Customer.email`, `Permission.name`, `Role.name`,
  `Group.name` and `User.username`
  is enforced twice: checked in the service to return a readable 409, and backed by a database
  unique constraint.
- **The permission names are written twice** — as string literals in `SecurityConfig` and as rows in
  `data.sql`. Nothing ties them together, so renaming a permission in one place and not the other
  silently locks everyone out of that endpoint. Extracting them into a shared constant or seeding
  them from code is the obvious next step.
- **Authentication is HTTP Basic only.** There is no session, no login endpoint, no logout, no
  token issuance or refresh. That is deliberate: it needs no extra dependency and is trivial to test.
  Swapping in JWT or form login means replacing the `httpBasic(...)` call in `SecurityConfig` and
  nothing else in the model.
- **`/h2-console/**` is `permitAll`.** Fine for a local dev database, not fine in any deployed
  environment — remove the exemption (and ideally the `spring-boot-h2console` dependency) first.
- **Nothing stops an administrator from deleting or disabling their own account**, or the last
  remaining `ADMIN`. A real deployment needs a guard on that.
- **`data.sql` is not covered by the test suite** — tests run with `spring.sql.init.mode=never`. The
  seed script was verified by starting the application and exercising each account over HTTP, but a
  future edit to it will not be caught by `./mvnw verify`.
- **SQLite was tried and rejected.** Hibernate's community `SQLiteDialect` emits a table-level
  `primary key (id)` instead of SQLite's inline `INTEGER PRIMARY KEY` rowid alias, so identity
  columns never auto-generate: inserts land with `NULL` ids and Hibernate reads those rows back as
  `null` entities. H2 has no such problem.
- The repository is on branch `master` with no remote configured.

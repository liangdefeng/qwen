# 7. Console (`ui`) Design

A server-side **Vaadin Flow** application. Every screen is Java: no JavaScript or TypeScript is
authored, no template files, no client-side framework of our own. Vaadin's `prepare-frontend` serves
the standard component set from its **precompiled bundle**, so the build triggers **no Node, npm or
Vite** step — verified by the absence of `node_modules` and of any downloaded toolchain in `~/.vaadin`
after a full build.

## 7.1 Package layout

```
ui/src/main/java/com/example/datamodel/ui/
├── UiApplication.java          @SpringBootApplication + @ConfigurationPropertiesScan
├── HomeView.java               @Route("")            — landing page, no access annotation
├── LoginView.java              @Route("login")        — @AnonymousAllowed, posts to Spring Security /login
├── MainLayout.java             RouterLayout           — navigation shell (H1 + RouterLinks)
├── CrudView.java               abstract reusable CRUD screen
├── CategoryView.java           @Route("categories")   — @RolesAllowed("ADMIN")
├── api/
│   ├── ApiClient.java          the only path to the REST API
│   ├── ApiProperties.java      @ConfigurationProperties("app.api") record
│   ├── ApiPage.java            {"content":[…],"page":{…}} envelope
│   ├── ApiCallException.java   status + raw response body
│   └── UiClientConfig.java     RestClient.Builder bean
├── dto/
│   ├── CategoryRequest.java    hand-maintained copy of the API's record
│   ├── CategoryResponse.java   hand-maintained copy of the API's record
│   └── MeResponse.java         hand-maintained copy of the API's record
└── security/
    ├── UiSecurityConfig.java           one session-based chain, Vaadin login view
    └── ApiAuthenticationProvider.java  verifies credentials against GET /api/me
```

`ui` does **not** depend on `api`. Sharing the jar would put Hibernate and the entities on the
console's classpath, which is what running separately is meant to avoid; the price is that `ui/dto`
duplicates the wire records and the two must be kept in step by hand. A drift shows up as a
deserialization failure, not a compile error.

## 7.2 `CrudView<T>` — the screen pattern

Everything the model screens share lives in one abstract class. A concrete view supplies four things
and gets a searchable grid, a toolbar, one dialog for create and edit, a delete confirmation, and a
"select a row first" guard on both Edit and Delete.

```java
protected CrudView(ApiClient api, String path, Class<T> itemType, String heading)

protected abstract void configureGrid(Grid<T> grid);   // columns
protected abstract Long idOf(T item);                  // identity for update/delete
protected abstract String describe(T item);            // how the row is named in dialogs
protected abstract Editor editorFor(T existing);       // form; existing == null means "create"

protected record Editor(Component form, Supplier<Object> request) { }
```

`Editor.request()` is a `Supplier` rather than a value because it must read the fields **at save
time**, not at dialog-construction time.

The constructed component tree is deliberately flat and discoverable:

```
VerticalLayout
├── H2(heading)
├── HorizontalLayout
│   ├── TextField(search, placeholder "Search", clear button)
│   ├── Button("New")  Button("Edit")  Button("Delete")
└── Grid<T>(single select)
```

`refresh()` is `public final` — public specifically so a test can drive it without going through a
listener.

### Behaviour

| Interaction | Effect |
| --- | --- |
| Typing in the search field | `addValueChangeListener` → `refresh()` on every change; no debounce |
| New | Opens the dialog with an empty form, header "New" |
| Edit with no selection | `Notification("Select a row to edit.")`. This guard is load-bearing: `editorFor(null)` is the **create** path, so without it an Edit click on an empty selection opens a "New" dialog and Save POSTs a row nobody asked for |
| Edit with a selection | Opens the dialog pre-filled from that row, header "Edit <describe(row)>" |
| Save (create) | `api.create(path, request, itemType)` → close → `refresh()` |
| Save (edit) | `api.update(path, idOf(existing), request, itemType)` → close → `refresh()` |
| Save failing | **The dialog stays open** — a 400 or 409 means the form is still wrong and its values are worth keeping. A `Notification` shows the API's message. |
| Delete with no selection | `Notification("Select a row to delete.")` |
| Delete with a selection | Confirmation dialog; confirming calls `api.delete` → close → `refresh()` |
| Any `ApiCallException` | `Notification.show(ex.getMessage())` — the API explains itself, so the user sees the server's own explanation rather than a stack trace |

### Three constraints imposed by the coverage gate

These are not style preferences. Each exists because of how JaCoCo counts code, and each is commented
in the source where it applies.

1. **Columns are declared with method references, not lambdas.**
   `grid.addColumn(CategoryResponse::name)` compiles to a direct method handle and adds no synthetic
   method. `grid.addColumn(c -> c.name())` would create a lambda that JaCoCo counts as a separate
   method requiring its own test.
2. **Row actions live on the toolbar, never in a per-row `ComponentRenderer`.** A renderer's lambda
   only runs when a real browser renders the row, so it is unreachable from a headless test.
3. **Dialog buttons go in the dialog body, not its footer.** The footer is not a `Component` parent,
   so its children are invisible to a headless component-tree walk.

The same reasoning explains `.<GrantedAuthority>map(SimpleGrantedAuthority::new)` in
`ApiAuthenticationProvider`: the explicit type witness keeps it a method reference rather than a
lambda.

## 7.3 `ApiClient`

One `RestClient`, built once in the constructor:

```java
builder.baseUrl(properties.baseUrl())
    .defaultHeaders(h -> h.setBasicAuth(properties.username(), properties.password()))
    .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
        throw new ApiCallException(response.getStatusCode().value(),
            new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
    })
    .build();
```

| Method | Wire behaviour |
| --- | --- |
| `findAll(path, search, itemType)` | `GET path`, adding `?search=` **only when the term has text**. Deserializes into `ApiPage<T>` and returns `page.content()`. |
| `create(path, request, responseType)` | `POST path` with the request as the body |
| `update(path, id, request, responseType)` | `PUT path/{id}` with the request as the body |
| `delete(path, id)` | `DELETE path/{id}`, bodiless |
| `authenticate(username, password)` | `GET /api/me` with a **per-request** Basic header that replaces the service account's default |

`ApiPage<T>` is resolved through
`ParameterizedTypeReference.forType(ResolvableType.forClassWithGenerics(ApiPage.class, itemType).getType())`
because the item type is only known at runtime.

**One status handler turns every non-2xx answer into an `ApiCallException`,** so no method needs its
own try/catch and the UI can show the server's explanation.

### Two limitations worth knowing

- **No paging.** `findAll` sends no `page` or `size` parameter and discards `ApiPage.Meta`, so the
  console always shows the API's default first page — 20 rows — with no way to reach the rest. Fine
  for the seeded dataset, wrong for a real one.
- **The exception message is the raw response body,** not the problem document's `detail`. The
  `ApiCallException` javadoc claims the message "carries the problem document's `detail` where there
  is one"; it actually carries the whole JSON body, which is what a `Notification` then displays.
  Recorded as [gap G-9](11-known-gaps-and-risks.md).

### `UiClientConfig`

Boot 4.1.3 does **not** auto-configure a `RestClient.Builder` from the webmvc starter alone, so one is
declared explicitly. `ApiClient` takes the builder rather than calling `RestClient.builder()` itself
specifically so a test can bind a `MockRestServiceServer` to it and assert what actually goes over
the wire.

## 7.4 Configuration

```yaml
server:
  port: 8081                 # the API owns 8080 by default

app:
  api:
    base-url: http://localhost:8080
    username: ui-service
    password: ui-service-password
```

Bound by `ApiProperties`, a `record` with `@ConfigurationProperties(prefix = "app.api")` and picked up
by `@ConfigurationPropertiesScan` on `UiApplication`.

On a machine where 8080 is already taken, **both** `--server.port` and `--app.api.base-url` must be
overridden — the base URL does not follow the port.

`UiSecurityConfig`'s chain bean is `@ConditionalOnWebApplication(type = SERVLET)` because Vaadin's
configurer resolves the login URL from the `ServletContext`; the non-web bootstrap probe would
otherwise fail while building the chain.

## 7.5 Frontend build

The `vaadin-maven-plugin` binds **only `prepare-frontend`**. It writes ~460 files to
`ui/src/main/frontend/generated/` — Vaadin's own client-side resources, including the React bundle
Vaadin 25 uses for its router outlet. They are generated output, not source: gitignored
(`**/src/main/frontend/generated/`) and excluded from the Sonar scan via `sonar.exclusions`.

A `vaadin-dev` dependency is declared `optional` because without it the embedded Tomcat context fails
to start with `'vaadin-dev-server' not found` — a failure **no Karibu test can catch**, since none of
them boot a real servlet container.

## 7.6 Adding a new screen

1. Add the wire records to `ui/dto` — a copy of the API's request and response records.
2. Create `<Thing>View extends CrudView<ThingResponse>` with `@Route("things")`,
   `layout = MainLayout.class`, and the `@RolesAllowed` that should guard it.
3. Implement `configureGrid` with **method references**, `idOf`, `describe` and `editorFor`.
4. Add a `RouterLink` in `MainLayout`.
5. Write a Karibu test in the shape of `CategoryViewTest` — mock `ApiClient`, drive the view, assert
   what it sent and how it reacted. Both API-failure paths need a test.
6. If the list should be searchable, add a `search` query and controller/service parameter to the API
   first; `ApiClient` already sends it, and an endpoint that ignores it fails silently.

## 7.7 What is not built

`CategoryView` is the only model screen. Product, User, Role, Permission and Group views do not
exist, and their list endpoints do not yet accept the `?search=` parameter that
`CategoryRepository.search` provides.

The two applications have **never been run together**. Each module is green in isolation, but the
console logging in against a live API is untested. Do that before trusting the split.

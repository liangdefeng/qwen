# P2 — Code defects

Five findings. None blocks the build; all are real and all are cheap to fix.

---

## F9 — Clicking **Edit** with no row selected opens a *create* dialog

`ui/src/main/java/com/example/datamodel/ui/CrudView.java`:

```java
this.editButton.addClickListener((event) -> openEditor(this.grid.asSingleSelect().getValue()));
this.deleteButton.addClickListener((event) -> confirmDelete());
```

and inside `openEditor`:

```java
dialog.setHeaderTitle(existing == null ? "New" : "Edit " + describe(existing));
...
if (existing == null) {
    this.api.create(this.path, editor.request().get(), this.itemType);
}
```

When nothing is selected, `getValue()` returns `null`, so `existing == null` — the same condition
that means "create". The user clicks **Edit**, gets a dialog titled **"New"**, and saving it issues
a `POST` rather than a `PUT`.

**The delete path already handles this correctly**, which makes the omission look like an oversight
rather than a decision:

```java
private void confirmDelete() {
    T selected = this.grid.asSingleSelect().getValue();
    if (selected == null) {
        Notification.show("Select a row to delete.");
        return;
    }
```

**Test coverage confirms the asymmetry.** `CategoryViewTest` has
`doesNothingWhenDeleteIsClickedWithoutASelection`, asserting `api.delete` is never called. There is
no equivalent for Edit. The 100% coverage gate did not catch this because the line *is* executed —
by the create path; branch coverage on `existing == null` is satisfied by the legitimate New flow.

This is the clearest illustration in the review of what a coverage gate does and does not buy.

**Fix** — mirror the delete guard:

```java
this.editButton.addClickListener((event) -> {
    T selected = this.grid.asSingleSelect().getValue();
    if (selected == null) {
        Notification.show("Select a row to edit.");
        return;
    }
    openEditor(selected);
});
```

Better still, have `openEditor` take a non-null item and give the create path its own method, so
"create" and "edit" stop sharing a `null` as their distinguishing signal.

Add the matching test: click Edit with no selection, assert no dialog opens and neither
`api.create` nor `api.update` is called. Note this touches `CrudView`, so it affects every future
view, and the new branch must be covered or the gate will fail.

---

## F10 — `ApiCallException`'s javadoc contradicts `ApiClient`, and users see raw JSON

`ApiCallException` documents:

> The message carries the problem document's **`detail`** where there is one, so the UI can show the
> user the same explanation an API client would see rather than a bare status code.

`ApiClient` actually does:

```java
.defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
    throw new ApiCallException(response.getStatusCode().value(),
            new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
})
```

That is the **entire raw response body**, not the parsed `detail`. The problem document is never
deserialised.

The consequence is user-visible. `CrudView.refresh()` and both dialog handlers do:

```java
catch (ApiCallException ex) {
    Notification.show(ex.getMessage());
}
```

so a duplicate-name error pops a notification reading:

```
{"detail":"A category named 'Hardware' already exists","instance":"/api/categories","status":409,"title":"Conflict"}
```

instead of *"A category named 'Hardware' already exists"*.

It compounds with [F13](#f13--error-responses-come-in-three-shapes): for a 403 or a malformed-body
400 the API returns Boot's error format, so the notification shows
`{"timestamp":...,"status":403,"error":"Forbidden",...}` — a body with no `detail` field at all.
And when the API is unreachable, `RestClient` throws `ResourceAccessException`, which is not an
`ApiCallException`, so it escapes the handler entirely.

**Fix:** parse the body in one place and degrade gracefully.

```java
.defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
    throw new ApiCallException(response.getStatusCode().value(), detailOf(response.getBody()));
})

private static String detailOf(InputStream body) throws IOException {
    String raw = new String(body.readAllBytes(), StandardCharsets.UTF_8);
    if (!StringUtils.hasText(raw)) {
        return "The API returned an error.";
    }
    try {
        JsonNode node = MAPPER.readTree(raw);
        JsonNode detail = node.get("detail");
        return detail != null ? detail.asText() : raw;
    }
    catch (JacksonException ex) {
        return raw;
    }
}
```

That satisfies the existing javadoc instead of contradicting it, and the fallback keeps the current
behaviour for bodies that are not problem documents.

Two related notes:

- **`ApiAuthenticationProvider` catches only `ApiCallException`.** If the API is *down* — the exact
  scenario both docs warn about with "start the API first" — `RestClient` throws
  `ResourceAccessException`, which is not an `AuthenticationException`. It escapes the provider, and
  the login screen shows an internal error rather than a readable "cannot reach the API". Worth
  catching and translating, since it is the most likely operator mistake in this system.
- **`ApiClient.findAll` dereferences `page.content()`** without a null check. A 200 with an empty
  body would NPE. Unlikely, but it is the one place in the client that trusts the response shape.

---

## F11 — Dead `app.api.*` configuration in the **api** module

`api/src/main/resources/application.yml` ends with:

```yaml
# Credentials the Vaadin UI uses to call this application's own REST API. ...
app:
  api:
    base-url: http://localhost:${server.port:8080}
    username: ui-service
    password: ui-service-password
```

**Nothing in the `api` module reads this.** `ApiProperties` — the only `@ConfigurationProperties(prefix = "app.api")`
class in the repository — lives in `ui`. A grep for `app.api` across `api/src` finds only this YAML
and a comment in `data.sql:88` that points at it.

This is a leftover from before commit `944d2a3` split the console out. The comment still describes
the old single-application world ("the Vaadin UI … calls this application's own REST API"). The
`ui` module has its own correct copy of this block in `ui/src/main/resources/application.yml`.

Two reasons to remove it beyond tidiness:

1. It puts the `ui-service` **plaintext password in a second file**. Already committed in `data.sql`,
   so not a new exposure — but one more place to rotate and one more to forget.
2. It is a trap for the next reader, who will reasonably assume the API consumes it.

`DataModelApiApplication` also carries `@ConfigurationPropertiesScan` with no
`@ConfigurationProperties` class in the module to find. Harmless, but it will be meaningless once
this block goes.

**Fix:** delete the `app:` block from `api/src/main/resources/application.yml` and update the
`data.sql:88` comment to point at `ui/src/main/resources/application.yml`.

---

## F12 — Undocumented `FACTOR_PASSWORD` authority leaks into `/api/me` and console sessions

Every account's `/api/me` response includes an authority nobody defined. **Verified live:**

```json
{"username":"viewer",
 "authorities":["FACTOR_PASSWORD","ROLE_READER","category:read","product:read"]}
```

Same for `admin`, `editor` and `ui-service`.

**Origin, confirmed from the jars:** `spring-security-core-7.1.3.jar`,
`AbstractUserDetailsAuthenticationProvider`, which constructs a
`org.springframework.security.core.authority.FactorGrantedAuthority`. It is part of Spring
Security 7's step-up / multi-factor authentication support (`RequiredFactor`) and records that
password authentication succeeded. It is **not** derived from the user's roles.

The codebase already knows about it — `SecurityApiTest:210` asserts it, with an honest comment:

```java
// Not one of ours: Spring Security 7 adds a FactorGrantedAuthority recording
// that password authentication succeeded. Harmless here, but it does mean the
// authenticated token carries one more authority than SecurityUser derived.
```

**But the documentation does not.** Both `QWEN.md` and `README.md` describe the authority set as
exactly two things — permission names as-is, and role names with a `ROLE_` prefix, de-duplicated.
That description is now incomplete, and the tests are ahead of the docs.

**Where it has an effect:** `MeController` returns `authentication.getAuthorities()` verbatim, and
the console's `ApiAuthenticationProvider` maps every one of them into `GrantedAuthority` objects
stored in the session:

```java
List<GrantedAuthority> authorities = me.authorities()
    .stream()
    .<GrantedAuthority>map(SimpleGrantedAuthority::new)
    .toList();
```

So every logged-in console user carries a `FACTOR_PASSWORD` authority that means nothing there.
Today it is inert — no rule grants on it. Two reasons not to leave it:

1. It is **noise in a security-relevant field**. Anyone auditing "what can this user do?" has to
   know that one entry is a framework artifact, and nothing in the API or docs says so.
2. It is **coupling to a framework default**. If Spring Security later gives `FACTOR_*` authorities
   meaning, or if step-up authentication is configured, this silently changes semantics.

**Fix options,** in increasing order of effort:

- **Document it.** Add `FACTOR_PASSWORD` to the authority description in both `QWEN.md` and
  `README.md`, noting it is framework-injected. Cheapest, and honest.
- **Filter it in `MeController`.** `/api/me` is a "what may I do?" endpoint; a factor marker is not
  an answer to that question. Excluding `FactorGrantedAuthority` (or names starting `FACTOR_`)
  keeps the contract clean and stops it propagating into console sessions.
- Leave it, but then the console should filter it when building authorities, so the two systems do
  not both carry something neither wants.

Whichever is chosen, `SecurityApiTest` already pins the current behaviour, so it will fail loudly on
change — which is the right setup.

---

## F13 — Error responses come in three shapes, not two

`QWEN.md` describes two: `ProblemDetail` for application errors, empty for 401/403. `ApiExceptionHandler`'s
own javadoc says *"every error this API raises … one consistent body shape for 400, 404, 409 and
constraint violations alike."*

**Verified live, there are three:**

| Case | Status | Body shape | Example |
|---|---|---|---|
| Bean Validation failure | 400 | **ProblemDetail** | `{"detail":"One or more request fields are invalid.","instance":"/api/categories","status":400,"title":"Bad Request","errors":{"name":"must not be blank"}}` |
| Unknown id | 404 | **ProblemDetail** | `{"detail":"Category 999 not found","instance":"/api/categories/999","status":404,"title":"Not Found"}` |
| Duplicate name | 409 | **ProblemDetail** | `{"detail":"A category named 'Hardware' already exists",...}` |
| FK violation on delete | 409 | **ProblemDetail** | `{"detail":"The operation could not be completed because it would violate a data constraint.",...}` |
| **Forbidden** | **403** | **Boot default** | `{"timestamp":"...","status":403,"error":"Forbidden","path":"/api/categories"}` |
| **Unmapped path** | **404** | **Boot default** | `{"timestamp":"...","status":404,"error":"Not Found","path":"/api/nope"}` |
| **Malformed JSON body** | **400** | **Boot default** | `{"timestamp":"...","status":400,"error":"Bad Request","path":"/api/categories"}` |
| **Wrong method** | **405** | **Boot default** | `{"timestamp":"...","status":405,"error":"Method Not Allowed","path":"/api/categories"}` |
| Unauthenticated | 401 | **empty** | `content-length: 0` + `WWW-Authenticate: Basic` |

`QWEN.md` does concede that *"framework-default errors (405, 500, …) still use Boot's standard
`/error` body"* because `spring.mvc.problemdetails.enabled` is `false`. So the 405 and the unmapped
404 are covered by that caveat. Two cases are **not**:

- **403** — documented as empty, actually Boot's JSON ([F3](02-p1-documentation-drift.md#f3--both-docs-say-403-returns-an-empty-body-it-does-not)).
- **Malformed JSON → 400.** `README.md`'s error table lists 400 as "Bean Validation failure" only.
  A client sending bad JSON gets a 400 with a completely different body from the 400 it gets for a
  blank `name`. Same status, two shapes.

The practical cost falls on the console, which cannot parse any of this reliably — see
[F10](#f10--apicallexceptions-javadoc-contradicts-apiclient-and-users-see-raw-json).

**Fix,** one line plus a decision:

```yaml
spring:
  mvc:
    problemdetails:
      enabled: true
```

That routes Spring MVC's own errors (400 malformed body, 404 unmapped, 405) through
`ProblemDetail`, collapsing three shapes into two. It will change response bodies, so it needs test
updates — and it does **not** cover 401/403, which are produced by the filter chain before the
`DispatcherServlet`.

Closing those last two needs the custom `AuthenticationEntryPoint` and `AccessDeniedHandler` that
`QWEN.md` already names as a deliberate follow-up. That follow-up is worth doing now: it is the
difference between "the API has one error format with documented exceptions" and "the API has one
error format". The two are a few lines each and would remove a whole class of client-side special
casing.

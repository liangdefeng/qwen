# 5. Security Design

## 5.1 Two applications, two chains, two session policies

| | `api` | `ui` |
| --- | --- | --- |
| Chain class | `security/SecurityConfig` | `ui/security/UiSecurityConfig` |
| Authentication | HTTP Basic against the `users` table | Form login, verified against the API's `GET /api/me` |
| Session | **none** — `SessionCreationPolicy.STATELESS` | Vaadin's HTTP session (server-side component state requires it) |
| CSRF | disabled | left enabled by Vaadin's configurer, which handles Vaadin's internal requests itself |
| Authorization | URL → permission matrix | `@RolesAllowed` per view, applied by Vaadin's navigation access control |
| Password store | BCrypt hashes in `users` | none — the console has no database |

Keeping these in one process was tried and abandoned: the opposite session policies fought, an
`/error` dispatch leaked from one chain into the other, and Vaadin installs a global
`SecurityContextHolderStrategy` that broke `@WithMockUser` across requests. See
[ADR-002](10-architecture-decisions.md#adr-002-two-deployable-applications-that-share-no-code).

## 5.2 API authentication

```mermaid
sequenceDiagram
    participant C as Client
    participant F as BasicAuthenticationFilter
    participant P as DaoAuthenticationProvider
    participant S as DatabaseUserDetailsService
    participant R as UserRepository

    C->>F: Authorization: Basic base64(user:pass)
    F->>P: UsernamePasswordAuthenticationToken
    P->>S: loadUserByUsername("editor")
    S->>R: findByUsername — @EntityGraph {"roles","roles.permissions"}
    R-->>S: User
    S-->>P: SecurityUser (authorities already derived)
    P->>P: BCrypt.matches(raw, passwordHash)
    alt unknown user, wrong password, or disabled
        P-->>C: 401 + WWW-Authenticate: Basic  (empty body)
    else matched
        P-->>F: authenticated token
        F-->>C: continues to authorization
    end
```

- `DatabaseUserDetailsService` is a `@Service` implementing `UserDetailsService`. **Defining it is
  what switches off Boot's generated in-memory password** — the auto-configured service backs off as
  soon as one exists.
- `loadUserByUsername` is `@Transactional(readOnly = true)` and maps to `SecurityUser` *inside* that
  transaction, so no lazy association is touched later.
- A **disabled** account is rejected before its password is compared (`UserDetails.isEnabled`).
- The 401 message does not distinguish an unknown user from a wrong password.

### `SecurityUser`

A **record** implementing `UserDetails`:

```java
public record SecurityUser(Long id, String username, String passwordHash, boolean enabled,
        List<String> authorityNames) implements UserDetails
```

Spring Security 7 made `isAccountNonExpired()`, `isAccountNonLocked()`,
`isCredentialsNonExpired()` **and** `isEnabled()` default methods (verified with `javap` against
`spring-security-core-7.1.3.jar`: only `getAuthorities`, `getPassword` and `getUsername` remain
abstract). `SecurityUser` overrides `isEnabled()` to return the stored flag — which is what makes a
disabled account really be rejected — and lets the other three default to `true`: the model has no
expiry or lockout concept, and inventing one silently would be worse than not having it.

`from(User)` derives authorities as the union over roles of every permission name plus every
`ROLE_`-prefixed role name, then `distinct().sorted()`. Sorting makes the authority list
deterministic, which matters for tests and for anything that logs it.

## 5.3 API authorization

Declared **URL-level in `SecurityConfig`**, not with `@PreAuthorize` on methods. Two reasons, both
load-bearing:

1. The whole access matrix reads in one place instead of being scattered across six controllers.
2. A denial is answered by the filter chain — the same place that answers an authentication failure —
   rather than surfacing as an exception from inside a service transaction.

**Rule order matters: the `GET` rule is declared before the catch-all `/**` rule for every resource,
and Spring Security applies the first match.** That ordering is the entire mechanism separating reads
from writes. Reversing two lines would grant `product:read` callers write access, and no test other
than `SecurityApiTest` would notice.

| Route pattern | Requirement |
| --- | --- |
| `/h2-console/**` | `permitAll` |
| `GET /api/categories`, `GET /api/categories/*` | `hasAuthority("category:read")` |
| `/api/categories/**` | `hasAuthority("category:write")` |
| `GET /api/products`, `GET /api/products/*` | `hasAuthority("product:read")` |
| `/api/products/**` | `hasAuthority("product:write")` |
| `GET /api/customers`, `GET /api/customers/*` | `hasAuthority("customer:read")` |
| `/api/customers/**` | `hasAuthority("customer:write")` |
| `GET /api/orders`, `GET /api/orders/*` | `hasAuthority("order:read")` |
| `/api/orders/**` | `hasAuthority("order:write")` — this catch-all is what covers `PUT /api/orders/{id}/status` |
| `GET /api/permissions`, `GET /api/permissions/*` | `hasAuthority("permission:read")` |
| `/api/permissions/**` | `hasAuthority("permission:write")` |
| `GET /api/groups`, `GET /api/groups/*` | `hasAuthority("group:read")` |
| `/api/groups/**` | `hasAuthority("group:write")` |
| `GET /api/roles`, `GET /api/roles/*` | `hasAuthority("role:read")` |
| `/api/roles/**` | `hasAuthority("role:write")` |
| `GET /api/users`, `GET /api/users/*` | `hasAuthority("user:read")` |
| `/api/users/**` | `hasAuthority("user:write")` |
| anything else (including `GET /api/me`) | `authenticated()` |

The single-`*` GET patterns exist because `/api/categories/**` would otherwise also match
`/api/categories/1` and demand write permission for a read.

`/api/me` requires **no permission** — only authentication, which the catch-all supplies. That is the
point: any account the console can log in as must be able to discover its own authorities.

## 5.4 CSRF, framing and the H2 console

```java
.csrf(AbstractHttpConfigurer::disable)
.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
.headers(h -> h.frameOptions(f -> f.sameOrigin()))
```

All three lines are needed together, and the reasoning is recorded in a comment above the call because
SonarQube rule `java:S4502` flags it. The finding is **Accepted, not fixed**, on the SonarQube issue
as well as in the source.

- **CSRF defends ambient authority** — a session cookie a browser replays automatically on a forged
  cross-site request. This API sets no cookie and keeps no session; every request carries its own
  Basic credentials, which an attacker's cross-site request cannot supply. There is nothing for a
  token to protect.
- **Boot 4.1.3's `H2ConsoleAutoConfiguration` defines no `SecurityFilterChain`** — verified with
  `javap`: it declares only `h2Console()` and `h2ConsoleLogger()`. So the console is not exempted by
  anyone else; `SecurityConfig` must permit `/h2-console/**` itself, and because the console renders
  inside a frame, `frameOptions` must be `SAME_ORIGIN` rather than the default `DENY`.

> **Do not "fix" S4502 by re-enabling CSRF** without changing the authentication model first.
> Measured on 2026-12-02: it fails **63 of 195 `api` tests**, every one a 403 where a success or a
> specific error was expected. It would also break the console's write path, because `ui`'s
> `ApiClient` issues `post`/`put`/`delete` carrying no CSRF token — a break the `ui` tests cannot
> catch, since they mock the API with `MockRestServiceServer`. The reasoning above stops holding the
> moment cookie- or session-based authentication is introduced on the API — revisit it then.

`/h2-console/**` being `permitAll` is acceptable for a local in-memory dev database and **must be
removed before deploying**, ideally along with the `spring-boot-h2console` dependency.

## 5.5 Credential and secret handling

| Rule | Where enforced |
| --- | --- |
| Plaintext passwords exist only at the boundary and inside `UserService` | `UserService` is the only class that touches `PasswordEncoder` |
| Hashes are never returned | `UserResponse` has no password field; `UserApiTest` asserts neither the field nor a `$2a$` substring appears |
| Hashes are never overwritten by accident | `UserUpdateRequest.password == null` keeps the stored hash |
| Length is bounded by the algorithm | `@Size(min = 8, max = 72)` — 72 is BCrypt's own ceiling; beyond it BCrypt silently truncates, so the boundary refuses instead |
| The console never retains a plaintext password | `ApiAuthenticationProvider` returns a `UsernamePasswordAuthenticationToken` whose credentials are `null` |
| Secrets are not in the POM | The SonarQube token is passed on the command line or via `SONAR_TOKEN`, never as a property |

**What is not handled:** the four seeded accounts have committed hashes *and* committed plaintext
(`admin/admin-password`, `editor/editor-password`, `viewer/viewer-password`,
`ui-service/ui-service-password`), and `app.api.password` is a plaintext property in
`ui/src/main/resources/application.yml`. Both are development fixtures and both must be rotated or
externalised before this configuration reaches anywhere that matters.

## 5.6 Console access control

### Login

```mermaid
sequenceDiagram
    participant B as Browser
    participant L as LoginView (/login)
    participant C as UiSecurityConfig chain
    participant A as ApiAuthenticationProvider
    participant API as api — GET /api/me

    B->>L: credentials submitted to the Spring Security login URL
    L->>C: POST /login
    C->>A: authenticate(UsernamePasswordAuthenticationToken)
    A->>API: GET /api/me  (Basic: the operator's own credentials)
    alt 401 / any error status
        API-->>A: ApiCallException
        A-->>C: BadCredentialsException("Bad credentials")
        C-->>B: login failure — no distinction between unknown user and wrong password
    else 200
        API-->>A: {username, authorities}
        A-->>C: token(username, credentials = null, authorities)
        C-->>B: session established, redirect to the console
    end
```

The password is used for that one call and then dropped. Nothing plaintext reaches the session.

Vaadin 25 has **no `VaadinWebSecurity`**; the replacement is

```java
http.authenticationProvider(this.authenticationProvider)
    .with(VaadinSecurityConfigurer.vaadin(), vaadin -> vaadin.loginView(LoginView.class));
```

The chain bean is `@ConditionalOnWebApplication(type = SERVLET)` because Vaadin's configurer resolves
the login URL from the `ServletContext` — the non-web bootstrap probe
(`shouldBootstrapApplication_whenMainIsInvoked`) would otherwise fail while building the chain.

### View annotations

Vaadin 25 removed its own `@PermitAll`, `@RolesAllowed` and `@DenyAll`. Verified against
`flow-server-25.3.9.jar`: `com.vaadin.flow.server.auth` now contains only `AnonymousAllowed` among
the access annotations, and `AccessAnnotationChecker` reads
`jakarta.annotation.security.{DenyAll,PermitAll,RolesAllowed}` plus Vaadin's `AnonymousAllowed`.

| View | Annotation | Effect |
| --- | --- | --- |
| `LoginView` | `@AnonymousAllowed` (`com.vaadin.flow.server.auth`) | Reachable without authentication — without it, navigation access control would bounce an anonymous caller to the login view and loop |
| `CategoryView` | `@RolesAllowed("ADMIN")` (`jakarta.annotation.security`) | Requires the `ROLE_ADMIN` authority fetched at login |
| `HomeView`, `MainLayout` | none | Vaadin's default for an unannotated view |

The annotation matches on the **`ROLE_`-prefixed** form, which is why `SecurityUser` emits both forms
even though `SecurityConfig` only uses the permission form.

`@RolesAllowed` is **load-bearing, not decorative**: because data calls go out under the shared
`ui-service` account, the annotation is the only thing distinguishing one logged-in user from
another.

> **Not verified at runtime.** Vaadin serves the same bootstrap HTML to every authenticated caller and
> applies navigation access control during the UIDL round-trip, so `curl` cannot observe the denial.
> It needs a Karibu test logging in a READER-only principal with `MockVaadin.login(...)`. Recorded as
> [gap G-5](11-known-gaps-and-risks.md).

### The service account and what it costs

Data calls use `ui-service` (ADMIN), configured in `app.api.*`. The API therefore sees **one identity
for all console traffic**, and its per-user permission matrix does not constrain console users at
all. Any view that is reachable in the console can perform any operation the console asks for,
regardless of the operator's own roles. `@RolesAllowed` on the view is the only gate.

This is a real weakening of the API's model, taken deliberately to avoid holding user plaintext
passwords in a session. The alternative — replaying the operator's own credentials on every data call
— would require storing them, which is worse. A third option, exchanging the login for a short-lived
token the API issues, removes the trade-off entirely and needs a token endpoint that does not exist
yet. See [ADR-013](10-architecture-decisions.md).

## 5.7 Threat considerations

| Threat | Position |
| --- | --- |
| Credential stuffing / password guessing | No rate limiting, no lockout, no MFA. `isAccountNonLocked()` defaults to `true`. Out of scope for a dev system; required before exposure. |
| User enumeration | The API answers 401 identically for unknown user and wrong password; so does the console's provider. But `POST /api/users` returns 409 on a duplicate username for anyone holding `user:write`, which does disclose existence. |
| Privilege escalation via self-service | **Nothing stops an administrator from deleting or disabling their own account, or the last remaining `ADMIN`.** No guard exists. |
| Session fixation / hijacking | Vaadin's own handling; the console sets no custom cookie policy. No HTTPS termination is configured anywhere — both apps listen on plain HTTP. |
| SQL injection | Parameterised throughout: derived queries, `@Query` with `:search` bound as a parameter, and `findAllById`. The search term is lower-cased and wrapped in `%` by `Search.likePattern`, never concatenated. |
| Mass assignment | Request records are explicit and closed; entities are never bound from a request body. |
| Sensitive data in logs | No password, hash or `Authorization` header is logged. The `local` profile enables SQL logging, which would print parameter *values* for anything written — do not enable it against real data. |
| Denial of service | No pagination ceiling: a client may request `?size=1000000`. No request-size limits beyond Tomcat's defaults. |
| Supply chain | Dependencies are managed by the Boot BOM and the Vaadin BOM; the container image tag is pinned explicitly (`postgres:18-alpine`) because Testcontainers' `DEFAULT_TAG` is postgres 9.6.12. |

## 5.8 Security test coverage

`SecurityApiTest` is the only API test class **without** a class-level `@WithMockUser`, because its
whole purpose is the rejections. Its fifteen tests drive the real filter chain end to end:

| Group | Tests |
| --- | --- |
| Authentication rejected | no credentials (asserting the `WWW-Authenticate: Basic` challenge), wrong password, unknown user, disabled account with the right password |
| Authorization | 200 holding the permission; 403 authenticated without it; administration endpoints closed to non-administrators and open to administrators; a `group:read`-only caller may list groups but not change them |
| Exemptions | `/h2-console` opens without authentication |
| Authority derivation | authorities derived from roles and de-duplicated across two roles sharing a permission; the hash and the `enabled` flag exposed to the authentication provider; `UsernameNotFoundException` when no user matches |
| `/api/me` | reports the caller's own authorities; refuses an unauthenticated caller |

The other API test classes each carry a class-level `@WithMockUser` granting **only the authorities
that class needs**, which keeps the filter chain active rather than switched off.

> **Never "fix" a 401 by adding `@AutoConfigureMockMvc(addFilters = false)`.** That disables the
> filter chain and silently stops testing authorization while the build stays green.

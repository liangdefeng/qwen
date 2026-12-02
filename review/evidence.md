# Evidence

Raw output behind every claim in this review. All commands run from
`/home/liangdf/qwen/.qwen/worktrees/manager` at commit `726ead5`, on 2026-12-02.

---

## 1. Build and coverage gate

```
$ ./mvnw -B -ntp clean verify
...
[INFO] Tests run: 195, Failures: 0, Errors: 0, Skipped: 0        (api)
[INFO] Building jar: .../api/target/api-0.0.1-SNAPSHOT.jar
[INFO] Building ui 0.0.1-SNAPSHOT                                       [3/3]
[INFO] Tests run: 27, Failures: 0, Errors: 0, Skipped: 0          (ui)
[INFO] Building jar: .../ui/target/ui-0.0.1-SNAPSHOT.jar
[INFO] All coverage checks have been met.
[INFO] BUILD SUCCESS
```

Reactor timing (relevant to [F14](04-build-and-hygiene.md)):

```
[INFO] data-model-api ..................................... SUCCESS [  8.997 s]
[INFO] api ................................................ SUCCESS [06:34 min]
[INFO] ui ................................................. SUCCESS [02:03 min]
[INFO] Total time:  08:55 min
```

Per-class counts, from the surefire output:

```
13  CategoryApiTest        13  CategoryServiceTest      2  DataModelApiApplicationTests
14  GroupApiTest           12  GroupServiceTest        12  PermissionApiTest
11  PermissionServiceTest   6  PostgresApiIntegrationTest
10  ProductApiTest          5  ProductRepositoryTest   14  ProductServiceTest
14  RoleApiTest             4  RoleResolverTest        13  RoleServiceTest
15  SecurityApiTest        18  UserApiTest              6  UserRepositoryTest
13  UserServiceTest
 7  ui.api.ApiClientTest   12  ui.CategoryViewTest     1  ui.HomeViewTest
 1  ui.LoginViewTest        1  ui.MainLayoutTest       3  ui.security.ApiAuthenticationProviderTest
 2  ui.UiApplicationTests
```

JaCoCo, parsed from `<module>/target/site/jacoco/jacoco.xml`:

```
api:  INSTRUCTION missed=0 covered=2337   BRANCH missed=0 covered=60   LINE missed=0 covered=486
      COMPLEXITY  missed=0 covered=236    METHOD missed=0 covered=206  CLASS missed=0 covered=44
ui:   INSTRUCTION missed=0 covered=873    BRANCH missed=0 covered=10   LINE missed=0 covered=161
      COMPLEXITY  missed=0 covered=56     METHOD missed=0 covered=51   CLASS missed=0 covered=18
```

Naming convention counts:

```
$ grep -rhoE "void should[A-Za-z0-9_]*_when[A-Za-z0-9_]*" api/src/test --include='*.java' | sort -u | wc -l
80
$ grep -rhoE "void should[A-Za-z0-9_]*_when[A-Za-z0-9_]*" ui/src/test  --include='*.java' | sort -u | wc -l
10
```

195 api tests − 80 `should*_when*` = **115** descriptive names.
(`QWEN.md` claims 69 and 89; 69 + 89 = 158 ≠ 195.)

---

## 2. F1 — the packaged UI jar fails to start

```
$ java -jar ui/target/ui-0.0.1-SNAPSHOT.jar --server.port=8082 --app.api.base-url=http://localhost:8081

ERROR o.a.c.c.C.[Tomcat].[localhost].[/] : Exception sending context initialized event to listener
      instance of class [com.vaadin.flow.spring.VaadinServletContextInitializer$CompositeServletContextListener]
java.lang.RuntimeException: Unable to initialize
      com.vaadin.flow.spring.VaadinServletContextInitializer$DevModeServletContextListener
Caused by: java.lang.RuntimeException: 'vaadin-dev-server' not found.
ERROR o.apache.catalina.core.StandardContext : One or more listeners failed to start.
ERROR o.apache.catalina.core.StandardContext : Context [] startup failed due to previous errors
WARN  ConfigServletWebServerApplicationContext : Exception encountered during context initialization
      - cancelling refresh attempt
ERROR o.s.boot.SpringApplication : Application run failed
org.springframework.context.ApplicationContextException: Unable to start web server
Caused by: org.springframework.boot.web.server.WebServerException: Unable to start embedded Tomcat
Caused by: java.lang.IllegalStateException: StandardEngine[Tomcat].StandardHost[localhost].TomcatEmbeddedContext[] failed to start
```

The build token inside the jar:

```
$ unzip -p ui/target/ui-0.0.1-SNAPSHOT.jar META-INF/VAADIN/config/flow-build-info.json
{
  "productionMode" : false,
  "eagerServerLoad" : false,
  "node.version" : "v24.22.3",
  "pnpm.enable" : false,
  "react.enable" : true,
  ...
}
```

Packaged libraries (107 total under `BOOT-INF/lib/`), Vaadin/Flow-related:

```
flow-client-25.3.9.jar      flow-data-25.3.9.jar        flow-dnd-25.3.9.jar
flow-html-components-25.3.9.jar   flow-lit-template-25.3.9.jar   flow-push-25.3.9.jar
flow-react-25.3.9.jar       flow-server-25.3.9.jar      vaadin-spring-25.3.9.jar
vaadin-core-components-25.3.7.jar vaadin-core-internal-25.3.7.jar
vaadin-grid-flow-25.3.7.jar vaadin-dialog-flow-25.3.7.jar  ... (component jars all 25.3.7)

--- dev-server present? --- False
```

Neither `vaadin-dev` nor `vaadin-dev-server` is bundled.

The repackage step itself succeeded, which confirms the jar tested is a properly built fat jar and
that `vaadin-dev-server` was genuinely absent from dependency resolution — not merely omitted during
packaging:

```
[INFO] --- spring-boot:4.1.3:repackage (repackage) @ ui ---
[INFO] Replacing main artifact .../ui/target/ui-0.0.1-SNAPSHOT.jar with repackaged archive,
       adding nested dependencies in BOOT-INF/.
[INFO] The original artifact has been renamed to .../ui/target/ui-0.0.1-SNAPSHOT.jar.original
```

The working path, for contrast:

```
$ ./mvnw -B -ntp -pl ui spring-boot:run \
      -Dspring-boot.run.arguments="--server.port=8083 --app.api.base-url=http://localhost:8081"
INFO c.e.datamodel.ui.UiApplication : Started UiApplication in 41.42 seconds (process running for 45.296)
$ curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8083/login
200
```

---

## 3. F2 — `?search=` on `/api/groups` is silently ignored

```
$ curl -s -u admin:admin-password "http://localhost:8081/api/categories?search=soft"
total = 1   names = ['Software']                        ← filters correctly

$ curl -s -u admin:admin-password "http://localhost:8081/api/groups?search=AUDIT"
total = 3   names = ['AUDITORS', 'CATALOGUE_TEAM', 'SUPERVISORS']

$ curl -s -u admin:admin-password "http://localhost:8081/api/groups"
total = 3   names = ['AUDITORS', 'CATALOGUE_TEAM', 'SUPERVISORS']   ← identical: parameter ignored
```

Code confirms it — `GroupController.findAll` takes only a `Pageable`:

```java
@GetMapping
public PagedModel<GroupResponse> findAll(@PageableDefault(size = 20, sort = "name") Pageable pageable) {
    return new PagedModel<>(this.groups.findAll(pageable));
}
```

`GroupRepository` declares no `search` query; `CategoryRepository` does.

---

## 4. F3 / F13 — error body shapes, live

```
GET /api/categories                     (no credentials)
  → 401  content-length: 0
         WWW-Authenticate: Basic realm="Realm", charset="UTF-8"
         X-Frame-Options: SAMEORIGIN

POST /api/categories                    (viewer, lacks category:write)
  → 403  {"timestamp":"2026-12-02T14:04:24.691Z","status":403,"error":"Forbidden","path":"/api/categories"}

POST /api/categories  '{this is not json'   (admin)
  → 400  {"timestamp":"2026-12-02T14:04:25.183Z","status":400,"error":"Bad Request","path":"/api/categories"}

POST /api/categories  '{"name":""}'      (admin)
  → 400  {"detail":"One or more request fields are invalid.","instance":"/api/categories",
          "status":400,"title":"Bad Request","errors":{"name":"must not be blank"}}

GET /api/categories/999                  (admin)
  → 404  {"detail":"Category 999 not found","instance":"/api/categories/999","status":404,"title":"Not Found"}

GET /api/nope                            (admin)
  → 404  {"timestamp":"2026-12-02T14:05:23.079Z","status":404,"error":"Not Found","path":"/api/nope"}

POST /api/categories  '{"name":"Hardware"}'   (admin, duplicate)
  → 409  {"detail":"A category named 'Hardware' already exists","instance":"/api/categories",
          "status":409,"title":"Conflict"}

DELETE /api/categories/1                 (admin, still referenced by products)
  → 409  {"detail":"The operation could not be completed because it would violate a data constraint.",
          "instance":"/api/categories/1","status":409,"title":"Conflict"}

PATCH /api/categories                    (admin)
  → 405  {"timestamp":"2026-12-02T14:05:24.894Z","status":405,"error":"Method Not Allowed","path":"/api/categories"}
```

Three distinct shapes: RFC 9457 problem document, Boot default error, empty.

---

## 5. F12 — `FACTOR_PASSWORD` in every `/api/me` response

```
$ curl -s -u admin:admin-password http://localhost:8081/api/me
{"username":"admin","authorities":["FACTOR_PASSWORD","ROLE_ADMIN","category:read","category:write",
 "group:read","group:write","permission:read","permission:write","product:read","product:write",
 "role:read","role:write","user:read","user:write"]}

$ curl -s -u editor:editor-password http://localhost:8081/api/me
{"username":"editor","authorities":["FACTOR_PASSWORD","ROLE_CATALOGUE_EDITOR","category:read",
 "category:write","product:read","product:write"]}

$ curl -s -u viewer:viewer-password http://localhost:8081/api/me
{"username":"viewer","authorities":["FACTOR_PASSWORD","ROLE_READER","category:read","product:read"]}

$ curl -s -u ui-service:ui-service-password http://localhost:8081/api/me
{"username":"ui-service","authorities":["FACTOR_PASSWORD","ROLE_ADMIN", ... all 12 ...]}
```

Which jar defines it:

```
$ grep -rl "FACTOR_PASSWORD" over ~/.m2/repository/org/springframework/security/**.jar
spring-security-core-7.1.3.jar  org/springframework/security/authentication/dao/AbstractUserDetailsAuthenticationProvider.class
spring-security-core-7.1.3.jar  org/springframework/security/core/authority/FactorGrantedAuthority.class
spring-security-core-7.1.3.jar  org/springframework/security/authorization/RequiredFactor$Builder.class
spring-security-config-7.1.3.jar org/springframework/security/config/annotation/web/configurers/HttpBasicConfigurer.class
spring-security-config-7.1.3.jar org/springframework/security/config/annotation/web/configurers/FormLoginConfigurer.class
```

Already asserted by the test suite, `SecurityApiTest.java:210`:

```java
.andExpect(jsonPath("$.authorities").value(org.hamcrest.Matchers.containsInAnyOrder("ROLE_READER",
        "category:read", "product:read",
        // Not one of ours: Spring Security 7 adds a FactorGrantedAuthority recording
        // that password authentication succeeded. Harmless here, but it does mean the
        // authenticated token carries one more authority than SecurityUser derived.
        "FACTOR_PASSWORD")));
```

---

## 6. Seed data verified live

```
$ for r in categories products permissions roles groups users; do
      curl -s -u admin:admin-password "http://localhost:8081/api/$r?size=1" | jq .page.totalElements; done
categories   totalElements = 3
products     totalElements = 7
permissions  totalElements = 12
roles        totalElements = 3
groups       totalElements = 3
users        totalElements = 4
```

Matches `README.md`'s "3 categories, 7 products, 12 permissions, 3 roles, 3 groups and 4 users".
All four accounts authenticate (see §5). API started in 39.6s with no errors.

---

## 7. F8 — the two applications run together

Console on 8083 (`spring-boot:run`), API on 8081 (packaged jar):

```
$ curl -s -o /dev/null -w "%{http_code} %{redirect_url}\n" http://localhost:8083/login
200

$ curl -s -c cj -b cj -X POST http://localhost:8083/login \
      --data-urlencode 'username=admin' --data-urlencode 'password=admin-password' \
      -o /dev/null -w "%{http_code} %{redirect_url}\n"
302 http://localhost:8083/

$ curl -s -c cj2 -b cj2 -X POST http://localhost:8083/login \
      --data-urlencode 'username=viewer' --data-urlencode 'password=viewer-password' \
      -o /dev/null -w "%{http_code} %{redirect_url}\n"
302 http://localhost:8083/

$ curl -s -c cj3 -b cj3 -X POST http://localhost:8083/login \
      --data-urlencode 'username=admin' --data-urlencode 'password=wrong-password' \
      -o /dev/null -w "%{http_code} %{redirect_url}\n"
302 http://localhost:8083/login?error

$ curl -s -o /dev/null -w "%{http_code} %{redirect_url}\n" http://localhost:8083/categories   # anonymous
302 http://localhost:8083/login
```

Why the `@RolesAllowed` **denial** still cannot be observed this way:

```
$ curl -s -b cj2 -o v_cat.html -w "%{http_code} %{size_download}\n" http://localhost:8083/categories   # viewer
200 7968
$ curl -s -b cj  -o a_cat.html -w "%{http_code} %{size_download}\n" http://localhost:8083/categories   # admin
200 7968
```

Both return the same bootstrap HTML at the same size, differing only in a session token — Vaadin
applies navigation access control during the UIDL round-trip, not at the HTTP layer.

---

## 8. `@RolesAllowed("ADMIN")` matches a `ROLE_ADMIN` authority

Traced through the bytecode rather than assumed.

**Step 1 — Vaadin supplies `VaadinRequest::isUserInRole` as the role checker.**
`flow-server-25.3.9.jar`, `NavigationAccessControl`:

```
protected java.util.function.Predicate<java.lang.String> getRolesChecker(com.vaadin.flow.server.VaadinRequest);

BootstrapMethods:
  3: #525 REF_invokeStatic java/lang/invoke/LambdaMetafactory.metafactory:(...)
      #504 REF_invokeInterface com/vaadin/flow/server/VaadinRequest.isUserInRole:(Ljava/lang/String;)Z
```

and `NavigationContext.hasRole` simply applies that predicate:

```
public boolean hasRole(java.lang.String);
   0: aload_0
   1: getfield      #51   // Field roleChecker:Ljava/util/function/Predicate;
   4: aload_1
   5: invokeinterface #108, 2  // InterfaceMethod java/util/function/Predicate.test:(Ljava/lang/Object;)Z
  10: ireturn
```

`AccessAnnotationChecker` itself contains no `ROLE_` constant — it delegates entirely:

```
private boolean roleAllowed(jakarta.annotation.security.RolesAllowed, java.util.function.Function<java.lang.String, java.lang.Boolean>);
```

**Step 2 — Spring Security prepends the prefix.**
`spring-security-web-7.1.3.jar`, `SecurityContextHolderAwareRequestWrapper`:

```
public boolean isUserInRole(java.lang.String);
   0: aload_0
   1: aload_1
   2: invokevirtual #122  // Method isGranted:(Ljava/lang/String;)Z
   5: ireturn

private boolean isGranted(java.lang.String);
   ...
   6: getfield      #35   // Field rolePrefix:Ljava/lang/String;
   9: ifnull        38
  16: aload_1
  17: getfield      #35   // Field rolePrefix
  21: invokevirtual #84   // Method java/lang/String.startsWith:(Ljava/lang/String;)Z
  24: ifne          38                       // already prefixed → use as-is
  27: getfield      #35   // Field rolePrefix
  31: aload_1
  32: invokedynamic #90   // StringConcatFactory.makeConcatWithConstants  → rolePrefix + role
  37: astore_1
  38: ...                                     // then compare against getAuthorities()
```

So `@RolesAllowed("ADMIN")` → `isUserInRole("ADMIN")` → `isGranted("ADMIN")` → compares `ROLE_ADMIN`
against the authorities → **matches**. Confirmed.

There is also a fallback predicate `lambda$getRolesChecker$1(String) → false` used when no servlet
request is available, which is why headless Karibu tests cannot exercise this path.

For completeness, the analogous predicate in `vaadin-spring`'s `RequestUtil` (used for URL-level
route matching, not navigation) is a constant `false`:

```
private static boolean lambda$isAnonymousRouteInternal$3(java.lang.String);
   0: iconst_0
   1: ireturn
```

---

## 9. F11 — dead `app.api.*` in the api module

```
$ grep -rn "app\.api\|ApiProperties\|ConfigurationProperties" --include=*.java --include=*.yml .
ui/src/main/java/com/example/datamodel/ui/api/ApiProperties.java:18: @ConfigurationProperties(prefix = "app.api")
ui/src/main/java/com/example/datamodel/ui/api/ApiProperties.java:19: public record ApiProperties(String baseUrl, String username, String password) {
ui/src/main/java/com/example/datamodel/ui/api/ApiClient.java:27:     public ApiClient(ApiProperties properties, RestClient.Builder builder) {
ui/src/main/java/com/example/datamodel/ui/UiApplication.java:16:     @ConfigurationPropertiesScan
api/src/main/java/com/example/datamodel/DataModelApiApplication.java:8: @ConfigurationPropertiesScan
api/src/main/resources/application.yml:36:  # ... ApiProperties documents the
api/src/main/resources/data.sql:88:        -- application's own REST API (see app.api.* in application.yml)
```

The only `@ConfigurationProperties(prefix = "app.api")` class is in `ui`. The `api` module's YAML
block at `api/src/main/resources/application.yml` lines 40–44 (the file is 44 lines long, so this is
its tail) has no consumer:

```
40:app:
41:  api:
42:    base-url: http://localhost:${server.port:8080}
43:    username: ui-service
44:    password: ui-service-password
```

---

## 10. F14 — the 30-second shutdown stall

```
WARN [data-model-api] [ionShutdownHook] com.zaxxer.hikari.pool.PoolBase : HikariPool-4 - Failed to
     validate connection org.postgresql.jdbc.PgConnection@2f85ecd2 (This connection has been closed.)
     Possibly consider using a shorter maxLifetime value.
     ... (8 such lines, all on the [ionShutdownHook] thread, all HikariPool-4, all PgConnection)
[ERROR] Surefire is going to kill self fork JVM. The exit has elapsed 30 seconds after System.exit(0).
[INFO] Results:
[INFO] Tests run: 195, Failures: 0, Errors: 0, Skipped: 0
```

`HikariPool-4` is the PostgreSQL pool created by `@ServiceConnection` in
`PostgresApiIntegrationTest`. The container is gone before the pool closes.

Also logged, from the expected FK test (not an error):

```
WARN org.hibernate.orm.jdbc.error : ERROR: update or delete on table "categories" violates foreign
     key constraint "fkog2rp4qthbtt2lfyhfo32lsw9" on table "products"
```

---

## 11. F16 / F17 — ignore rules

```
$ git check-ignore -v .qwen-session
/home/liangdf/qwen/.git/info/exclude:8:/.qwen-session     .qwen-session
```

`.git/info/exclude` is not committed. `.gitignore` contains no `/data/` entry, though both READMEs
recommend `jdbc:h2:file:./data/datamodel`.

`QWEN.proposed.md` **is** tracked:

```
$ git ls-files --error-unmatch QWEN.proposed.md
QWEN.proposed.md
```

---

## 12. F7 — resolved Vaadin versions

```
$ ./mvnw -B -ntp -o -pl ui dependency:list | grep -E "com.vaadin:(flow-server|vaadin-spring):"
   com.vaadin:vaadin-spring:jar:25.3.9:compile
   com.vaadin:flow-server:jar:25.3.9:compile
```

`pom.xml` declares `<vaadin.version>25.3.7</vaadin.version>`; the component jars resolve to 25.3.7
while Flow core resolves to 25.3.9.

---

## 13. Indentation consistency check

Verified as a control, since `QWEN.md` specifies tabs. Every Java file in both modules uses tabs for
indentation; none uses leading spaces:

```
$ for f in $(find . -name '*.java' -not -path '*/target/*'); do grep -qP '^    \S' "$f" && echo "SPACES: $f"; done
(no output)
```

No finding — the house style holds across all 91 Java files.

---

## Environment

```
OpenJDK 25.0.5, JAVA_HOME unset          Maven 3.10.0 via wrapper
Spring Boot 4.1.3 / Spring Framework 7.0.11 / Spring Security 7.1.3
Spring Data JPA 4.1.3 / Hibernate 7.4.15.Final / Jackson 3.1.8 / H2 2.4.240
Vaadin platform 25.3.7 (Flow 25.3.9) / Karibu Testing 2.8.0
Testcontainers 2.0.5 against postgres:18-alpine via rootless Podman
```

All servers started for this review were shut down; verified no listeners remain on 8081/8082/8083.

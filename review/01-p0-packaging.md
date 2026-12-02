# F1 — P0: the packaged console cannot start

**Severity:** blocking — the `ui` module has no working deployment path
**Status:** reproduced, root cause confirmed
**Reported against:** `ui/pom.xml`, `README.md:56`

---

## What happens

`README.md` documents this as a supported way to run the console:

```bash
java -jar ui/target/ui-0.0.1-SNAPSHOT.jar --server.port=8082 --app.api.base-url=http://localhost:8081
```

Run against the artifact produced by `./mvnw clean package -DskipTests`, it **fails to boot**:

```
ERROR o.a.c.c.C.[Tomcat].[localhost].[/] : Exception sending context initialized event to listener
      instance of class [com.vaadin.flow.spring.VaadinServletContextInitializer$CompositeServletContextListener]
java.lang.RuntimeException: Unable to initialize
      com.vaadin.flow.spring.VaadinServletContextInitializer$DevModeServletContextListener
Caused by: java.lang.RuntimeException: 'vaadin-dev-server' not found.
ERROR o.apache.catalina.core.StandardContext : Context [] startup failed due to previous errors
ERROR o.s.boot.SpringApplication : Application run failed
```

Nothing is served. The API jar, by contrast, starts fine.

---

## Root cause

Two facts, both read straight out of the built jar:

**1. The jar is built in development mode.**

```
$ unzip -p ui/target/ui-0.0.1-SNAPSHOT.jar META-INF/VAADIN/config/flow-build-info.json
{
  "productionMode" : false,
  ...
}
```

**2. `vaadin-dev-server` is not in the jar.**

Of the 107 libraries under `BOOT-INF/lib/`, none is `vaadin-dev-server`, and `vaadin-dev` itself is
absent too.

`ui/pom.xml` declares:

```xml
<dependency>
    <groupId>com.vaadin</groupId>
    <artifactId>vaadin-dev</artifactId>
    <optional>true</optional>
</dependency>
```

with the comment *"Without it the embedded Tomcat context fails to start with `'vaadin-dev-server'
not found'"* — so this failure was hit before and the dependency was added to fix it. **The fix does
not survive packaging.** `vaadin-dev` is a pom-packaged aggregator, and Maven optionality propagates
to transitives: `vaadin-dev-server` never reaches the runtime classpath, so `spring-boot:repackage`
has nothing to bundle.

Net effect: the jar is a development-mode artifact with no dev server. Vaadin's
`DevModeServletContextListener` cannot initialise, Tomcat's context fails, and the process dies.

**`./mvnw -pl ui spring-boot:run` does work** — verified, started in 41.4s and served `/login`. So
this is specifically a *packaging* failure, which is why the development workflow never surfaced it.

---

## Why the build did not catch it

- All 27 `ui` tests are Karibu tests. They build views inside a **mocked** Vaadin session; none boots
  a servlet container, so none loads `DevModeServletContextListener`.
- `UiApplicationTests` uses a non-web context (`web-application-type=none`) so the `main` method can
  be covered without disturbing the other test contexts.
- `spring-boot:repackage` succeeds and produces a jar. Nothing then *runs* it.

The 100% coverage gate measures the code that executes in tests. It cannot measure whether the
assembled artifact boots. This is the structural blind spot the finding exposes.

---

## Two things are actually wrong

It is worth separating them, because they need different fixes:

1. **No production build is configured at all.** `vaadin-maven-plugin` binds only
   `prepare-frontend`. There is no `build-frontend` goal and no `production` profile, so
   `productionMode` can never be `true`. Even with the dev server present, shipping a
   development-mode artifact is wrong: it serves unbundled resources and expects a Node toolchain.
2. **The `vaadin-dev` dependency is load-bearing but optional.** As long as development mode is the
   only mode, the console needs that dev server at runtime, and `<optional>true</optional>` means the
   fat jar will never contain it.

---

## Recommended fix

Add a real production profile and make it the deployment path. In `ui/pom.xml`:

```xml
<profiles>
    <profile>
        <id>production</id>
        <build>
            <plugins>
                <plugin>
                    <groupId>com.vaadin</groupId>
                    <artifactId>vaadin-maven-plugin</artifactId>
                    <version>${vaadin.version}</version>
                    <executions>
                        <execution>
                            <goals>
                                <goal>prepare-frontend</goal>
                                <goal>build-frontend</goal>
                            </goals>
                        </execution>
                    </executions>
                    <configuration>
                        <productionMode>true</productionMode>
                    </configuration>
                </plugin>
            </plugins>
        </build>
    </profile>
</profiles>
```

then `./mvnw clean package -Pproduction -DskipTests`.

**Caveat to check before committing to this:** `build-frontend` will want a Node toolchain.
`QWEN.md` records that no Node/npm/Vite build currently runs and none is downloaded — that is true
*because* only `prepare-frontend` is bound. A production bundle is a genuine frontend build, so this
changes that documented fact and may require Node to be available. Verify it locally before
promising the profile in the README.

**And regardless of which way the build goes**, add a guard so this cannot regress silently. The
cheapest version is a smoke test that starts the packaged jar:

```bash
java -jar ui/target/ui-*.jar --server.port=0 &   # assert the context comes up, then kill
```

A single `@SpringBootTest(webEnvironment = RANDOM_PORT)` in `ui` would also have caught it — it boots
a real Tomcat. That is probably the better fit here, since it runs inside the existing gate and
needs no shell. Note it would need the same `@ConditionalOnWebApplication` guard that
`UiSecurityConfig.filterChain` already carries.

---

## Documentation to correct once fixed

- `README.md:56` — the `java -jar ui/...` line, currently broken.
- `README.md` "Vaadin console" section — the claim that no frontend build is triggered will no
  longer hold under `-Pproduction`.
- `QWEN.md` — same, plus the "no Node, npm or Vite build is triggered" assertion.

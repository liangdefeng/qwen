# P3 — Build and repository hygiene

Four findings. None affects correctness; all affect how the project feels to work on day to day.

---

## F14 — Every `./mvnw verify` wastes 30 seconds on a shutdown race

The build ends the `api` module with:

```
[ERROR] Surefire is going to kill self fork JVM. The exit has elapsed 30 seconds after System.exit(0).
```

The lines immediately before it show why:

```
WARN [ionShutdownHook] com.zaxxer.hikari.pool.PoolBase : HikariPool-4 - Failed to validate
     connection org.postgresql.jdbc.PgConnection@2f85ecd2 (This connection has been closed.)
WARN ... Failed to validate connection ... (This connection has been closed.)
     × 8
```

**Root cause:** the Testcontainers PostgreSQL container is torn down *before* the Spring context
closes its Hikari pool. The shutdown hook then walks a pool of connections that no longer exist,
validating each one against a dead socket until it times out, and Surefire has to kill the fork.

This is a lifecycle-ordering issue in `PostgresApiIntegrationTest`, not a test failure — all 6 tests
pass and the counters are unaffected. But it costs **30 seconds on every single `verify`**, which is
the command the project's own guidance says to trust and run often.

For scale, the full reactor takes 08:55 (api 06:34, ui 02:03), so this one stall is roughly **6% of
every build** — and it lands entirely in the `api` module, which is the one developers iterate on
most. That adds up fast, and the `[ERROR]` line is alarming enough that a future contributor may
waste time chasing a non-bug.

**Likely fixes,** worth trying in this order:

1. Make the container a **singleton held by a static field with a JVM shutdown hook** (the standard
   Testcontainers pattern) rather than a per-class `@Container`, so it outlives every Spring context
   and is reaped last.
2. Or annotate the test class so the Spring `DirtiesContext` phase runs before container teardown —
   `@DirtiesContext(classMode = AFTER_CLASS)` forces the context (and its pool) to close while the
   container is still up.
3. Or shorten the pain directly: `spring.datasource.hikari.connection-timeout` /
   `validation-timeout` in `application-test.yml` for the Postgres profile.

Option 1 or 2 fixes the cause; option 3 only shrinks the window.

---

## F15 — The console's default configuration cannot work on this machine

`ui/src/main/resources/application.yml`:

```yaml
server:
  port: 8081
app:
  api:
    base-url: http://localhost:8080
```

`QWEN.md` and `README.md` both record that **port 8080 is permanently occupied** on this machine by
an unrelated Tomcat service, and that the API must therefore run on 8081.

So the shipped defaults are wrong twice over here:

- `base-url` points at 8080, where the API cannot start → the console cannot authenticate anyone.
- `server.port: 8081` is the port the API has to move *to* → running both with defaults collides.

Both documents tell you to override on the command line, so nothing is broken *if you read them
first*. But the defaults describe a topology this machine cannot provide, which guarantees a
confusing first run for anyone who does not.

**Suggested fix:** pick defaults that do not collide and say so in the file. Either move the console
to 8082 in `application.yml` (leaving `base-url` at 8080 for a conventional deployment), or add an
`application-local.yml` for the `ui` module mirroring what `api` already has, holding this machine's
8081/8082 arrangement. The `api` module's `local` profile is the existing precedent.

Note this interacts with [F1](01-p0-packaging.md): since the jar cannot start at all, `spring-boot:run`
with explicit arguments is currently the *only* way to run the console, which is what hides the
default-port problem.

---

## F16 — `data/` is not gitignored

`.gitignore` covers `target/`, IDE files, `.sonar/`, and Vaadin's generated frontend — all correct
and well-commented. But both `README.md` and `QWEN.md` recommend, for persistence across runs:

> point `spring.datasource.url` at `jdbc:h2:file:./data/datamodel`

Following that advice creates `data/datamodel.mv.db` and `data/datamodel.trace.db` as **untracked
files that are not ignored**. They would show up in every `git status` and are one careless
`git add -A` away from committing a database — which, given `data.sql` seeds real BCrypt hashes and
the `users` table, is not a file you want in history.

**Fix:** add to `.gitignore`:

```gitignore
### Local H2 file database (see spring.datasource.url in the READMEs) ###
/data/
```

---

## F17 — `.qwen-session` is excluded locally only

`.qwen-session` does not appear in `.gitignore`. It is excluded via `.git/info/exclude`:

```
$ git check-ignore -v .qwen-session
/home/liangdf/qwen/.git/info/exclude:8:/.qwen-session    .qwen-session
```

`.git/info/exclude` is **not** committed and does not propagate. Anyone else cloning this repository,
or any fresh worktree created from the remote, gets no such exclusion — the file will show up as
untracked for them. It also does not apply to the two sibling worktrees unless they share this
`.git` directory (they do here, since they are linked worktrees of the same repository, so the
practical impact today is limited).

**Fix:** move the entry from `.git/info/exclude` into `.gitignore` so it is shared. Low priority, but
it is a one-line change that makes the exclusion survive a clone.

---

## Minor observations, not worth separate findings

- **`HELP.md` is in `.gitignore`** but no such file exists. Left over from Initializr scaffolding.
  Harmless.
- **`api` has no `application-test.yml` entry for the Postgres tier** — the container tests rely on
  `@ServiceConnection` overriding the datasource, which is correct, but it means the Hikari tuning
  suggested in [F14](#f14--every-mvnw-verify-wastes-30-seconds-on-a-shutdown-race) would need to go
  somewhere that only affects that tier.
- **`SecurityConfig`'s permission strings and `data.sql`'s permission rows are still two
  unsynchronised lists.** Both docs flag this, and I verified they are currently **in step** — all 12
  permissions seeded, all 12 matched by a rule, and the live 401/403/200 matrix behaves exactly as
  the README's table describes. So the risk is latent, not active. It remains the highest-value
  refactor on the list, because the failure mode (silently locking everyone out of one endpoint) is
  severe and invisible to the test suite.

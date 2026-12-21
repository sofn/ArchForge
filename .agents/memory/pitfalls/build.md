# Pitfalls — build / Gradle / local run

- **`bootRun` can go UP-TO-DATE after a failed start** and silently skip a real restart. For manual smoke runs prefer `bootJar` + `java -jar build/libs/*.jar`.
- **`--enable-preview` is a JVM flag**: it must come BEFORE `-jar` (`java --enable-preview -jar app.jar`), otherwise `UnsupportedClassVersionError`.
- **Rebuilding a jar overwrites the file a running process mapped** → `ClassNotFoundException` on inner classes. Kill the old process before/after `bootJar`, then restart.
- **`pkill -f java -jar` can match your own shell command line** and kill the shell. Use `pgrep -f` + explicit PID, or `jps`.
- **Dev datasource needs `DB_PASSWORD` env** — the compose PG password, not a guess; missing it surfaces as `PSQLException` at startup.
- **`ErrorInfo` formats with slf4j `{}`**: `{0}` placeholders in an `ErrorCode` message are never replaced, and args passed to a code whose message has no placeholder are dropped (the client only sees the bare code message). Use `{}` and a placeholder wherever a detail is passed.
- **Error Prone `UnrecognisedJavadocTag` (+ `-Werror`)** fires on some `{@code …}` snippets in field-level Javadoc (seen with `{@code _ -}` and several adjacent `{@code}`s in one sentence); write plain text instead of fighting it. `MissingSummary` needs a summary sentence before `@param`.
- **`pkill -f` with the jar name inside your own command line kills your shell** (hit again 2026-10): find the PID with `ss -ltnp | grep :8080` and `kill <pid>`.
- **Moving the actuator to `management.server.port` also moves `/actuator/health`**: keep a probe on the business port (`management.endpoint.health.probes.add-additional-paths=true` → `/livez`, `/readyz`) and add it to `AdminSaTokenConfig.PUBLIC_PATHS`, or orchestrator probes get 401.
- **`Observation.start(...)` without `openScope()` creates a span that is never *current***: `tracer.currentSpan()` is null for the whole request and MDC `traceId` stays empty. The hand-rolled `OtelTracer` in trace-starter also passes a no-op event publisher, so Boot's `Slf4JEventListener` never populates MDC — `RequestLogFilter` sets `traceId`/`spanId` itself.
- **Do not reuse Spring Boot's metric names for custom observations** (`http.server.requests`): two families with different tag sets double every `sum()` and put raw paths into labels.
- **A test that reads files outside its module must declare them as task inputs**: with `org.gradle.caching=true` a change
  to `docker/*.yml` or `scripts/*.sh` alone is served the cached (green) result of `DeploymentArtifactsConsistencyTest`
  — server-admin's `test` task lists them under `deploymentArtifacts`.
- **`@ConfigurationProperties` binding keeps an unresolved `${VAR}` as literal text** instead of failing: a missing
  `CORS_ALLOWED_ORIGINS` bound the origin `"${CORS_ALLOWED_ORIGINS}"`. Fail-fast checks must reject values containing `${`.
- **Java regex recurses per repetition of a group with alternation** (`"(?:[^"\\]|\\.)*"`): a long value overflows the
  stack (2026-10: the request-log masker turned `GET /admin/auth/captchaImage` — a 30 KB base64 field whose key contains
  "captcha" — into a 500 and appended an error page to the response; an escape-heavy login body did the same). Scan
  untrusted text with a linear loop; never put `(?:a|b)*` over attacker-sized input. A logging filter must also never
  let its own failure reach the response (catch in the `finally`).
- **A one-shot CLI process that boots the app is a full node** unless told otherwise: `meta check/export/import` used to
  start db-scheduler (picking up due jobs, waiting up to 2×30 min for them on shutdown). Pass
  `--spring.main.web-application-type=none --arch-forge.scheduler.enabled=false`.
- **A major upgrade can remove a dependency you never declared** (2026-12, Redisson 3 → 4): Redisson 3 brought
  Jackson 2 (`jackson-databind`, `jackson-datatype-jsr310`, `jackson-dataformat-yaml`). sa-token-jackson and
  db-scheduler's `JacksonSerializer` declare Jackson 2 as *optional*, so both applications failed to start, and the
  contract writer stopped compiling. Whoever uses a library declares it; check `dependencyInsight` before a major.
- **One dependency can drag a Boot-managed library past the Boot BOM**: springdoc 3.2.1 → swagger-core 3.0.0 →
  Jackson 3.2.3 while Boot 4.2.0 manages 3.1.8 (Gradle takes the highest). After every dependency bump compare
  `dependencyInsight --dependency jackson-databind` with the BOM; springdoc stays on 3.2.0 until Boot moves.
- **OpenTelemetry SDK 1.68 returns a no-op tracer while no span processor is registered**: spans are invalid,
  `tracer.currentSpan()` is null, MDC gets no trace id. A test that builds `SdkTracerProvider.builder().build()`
  tests nothing; a deployment without an exporter loses trace ids in the logs.
- **New Error Prone / commons-csv / Redisson releases turn into compile errors through `-Werror`** (deprecations and
  new checks). Fix the code; do not downgrade the check.
- **A Spock `Specification` does not inherit `AbstractIntegrationTest`'s `@Tag("slow")`** (it cannot extend it), and a
  spec that only delegates to `registerInfrastructureProperties` never mentions `org.testcontainers`: `checkSlowTags`
  missed `AdminApiIntegrationTest.groovy`, so the Docker-less `verify` was red on a clean `main` (2026-12). Tag such
  specs with `spock.lang.Tag("slow")`; `checkSlowTags` now also flags the delegation and any untagged `@SpringBootTest`.
- **Under `archforge mcp` stdout is the protocol channel** — the wrapper's rebuild notice and any command's own
  printing must not reach it; tool calls run the CLI as a child process and capture its output.

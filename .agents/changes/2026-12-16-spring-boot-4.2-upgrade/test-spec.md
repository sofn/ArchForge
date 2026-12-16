# Test Spec: Spring Boot 4.2 upgrade

## Scope matrix

| Layer | In scope | Out of scope / skipped (+ reason) |
|-------|----------|-----------------------------------|
| Static analysis | Error Prone + NullAway, Checkstyle, SpotBugs, Forbidden APIs, Spotless — all modules (`./gradlew verify`) | — |
| Unit | all modules, JUnit 6 + Spock | — |
| Integration (Testcontainers) | all `@Tag("slow")` / `contract` tests — Docker is available | RustFS/S3 opt-in tests (`-Darch-forge.embedded.s3=true`) — off by default in CI too |
| Architecture | ArchUnit `ARCH-*`, `ModulithIntegrationTest`, JaCoCo floors | — |
| Contract | regenerate + freshness diff, Redocly lint, `oasdiff breaking` vs `origin/main`, error-code registration, client `gen:api` diff | — |
| Publishing | `publishToMavenLocal`, `archforge new` scaffold gate | publishing to a remote repository |
| Smoke (real jars) | server-admin + server-web, dev profile and prod topology | staging profile (same topology as prod) |
| Client | Admin typecheck / vitest / build; Web typecheck / vitest / lint / build | `pnpm audit` (not affected by a backend upgrade), Web bundle `size:check` |
| End-to-end | Web Playwright 4 specs; Admin browser smoke | Admin has no e2e suite — the smoke is a scripted checklist, not a regression suite |
| Dependency CVE scan | — | `dependencyCheckAnalyze` needs `OWASP_NVD_API_KEY`, which is not set here; the CI job covers it |
| Native image | — | no `native-image` toolchain; plugin not upgraded for that reason |
| Images | — | `docker build` of fulljre / jlink / allinone images — not part of the request; reported as not checked |

## Cases

| Case | Given | When | Then | Type |
|------|-------|------|------|------|
| Baseline | untouched `main` | `./gradlew verify` | PASS — reference for every later comparison | gate |
| Full gates | all upgrade commits | `./gradlew verify` | PASS banner, no excluded tags | gate |
| Contract unchanged or compatible | upgraded springdoc | `generateOpenApi` + `oasdiff breaking` | no diff, or a non-breaking diff committed with the change | contract |
| Scaffold | CLI jar built | `archforge new scaffold-probe` + `module new probe` | no `project(":archforge-` in Gradle files; Boot 4.2.0 in the generated build | gate |
| Admin boots (dev) | dev PG + Redis | `java --enable-preview -jar archforge-server-admin.jar` | `/actuator/health` UP; Flyway validates; no new WARN/ERROR | smoke |
| Web boots (dev) | same | `java --enable-preview -jar archforge-server-web.jar` | `/actuator/health` UP | smoke |
| Prod topology | prod profile, generated RSA key, local file storage | boot each jar | `/livez` + `/readyz` 200, `/actuator/health` 404 on business port, `jvm_` metrics on management port | smoke |
| Admin login | server-admin :8080 + Vite :8848 | log in as `admin` with captcha read from Redis | lands on dashboard; RSA-OAEP password accepted | e2e |
| Admin pages | logged in | open user list, meta-table list, scheduler jobs; log out | data renders; no console error; no 5xx | e2e |
| Web anonymous | server-web :8081 + Next :3000 | `home`, `locale`, `articles` specs | pass | e2e |
| Web auth | a web user registered through the public API | `auth` spec with `E2E_USERNAME`/`E2E_PASSWORD` | pass — not skipped | e2e |
| Tracing still wired | upgraded Micrometer/OTel | a request through `RequestLogFilter` | `traceId` present in the log line (`RequestLogFilter` tests + smoke log) | regression |
| Request-log masking | upgraded Jackson/regex paths | existing `RequestLog*` tests | pass | regression |

## Environment

- Docker required: yes (Testcontainers, dev PostgreSQL, dev Redis).
- Services started and stopped by this change: dev Redis container, server-admin :8080, server-web :8081,
  Vite :8848, Next :3000. Stopped by explicit PID (`ss -ltnp`), never `pkill -f`.
- A skipped or unrunnable case is reported as skipped with its reason — never as passed.

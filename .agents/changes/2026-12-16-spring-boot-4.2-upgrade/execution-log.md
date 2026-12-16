# Execution Log: Spring Boot 4.2 upgrade

Append-only. One block per work round. Never rewrite earlier entries.

## 2026-12-16 17:35 — round 1 (T0 baseline)

**Changed**: nothing (untouched `main` @ f9b21a0d).
**Commands**:
```
$ ./gradlew verify --console=plain          # Boot 4.1.0, Gradle 9.5.1, cold caches
 ARCHFORGE VERIFY ... Result: PASS
BUILD SUCCESSFUL in 10m 38s
312 actionable tasks: 310 executed, 1 from cache, 1 up-to-date
$ (sum of build/test-results/test/*.xml)
tests=948 skipped=1 failures=0 errors=0
```
**Findings**: baseline is green. 705 compiler/javadoc warning lines, 12 deprecation lines — reference for later rounds.
**Warnings**: none blocking.
**Skipped**: —
**Services**: none started (Testcontainers only).

## 2026-12-16 17:45 — round 2 (T1 Spring Boot 4.2.0)

**Changed**: 14 version literals (8 build files, incl. the `archforge new` template);
`archforge-infrastructure/src/test/java/.../frame/filter/RequestLogFilterTraceTest.java`.
**Commands**:
```
$ ./gradlew compileJava compileTestJava checkstyleMain checkstyleTest
BUILD SUCCESSFUL in 2m 52s                       # no source change needed to compile
$ ./gradlew :archforge-server-admin:test :archforge-server-web:test :archforge-infrastructure:test
RequestLogFilterTraceTest > traceIdIsInMdcForTheWholeRequestAndGoneAfterwards() FAILED
    AssertionFailedError: traceId missing from MDC          # 37 tests completed, 1 failed
$ (probe) sdk.getTracer("test").getClass()  -> io.opentelemetry.api.trace.DefaultTracer
          provider: spanProcessor=NoopSpanProcessor{}  telemetry.sdk.version="1.68.0"
$ ./gradlew :archforge-infrastructure:test --tests '*RequestLogFilterTraceTest*'      # after the fixture fix
tests="3" skipped="0" failures="0" errors="0"
$ ./gradlew :archforge-server-admin:test :archforge-server-web:test :archforge-infrastructure:test
server-admin tests=333 failures=0 · server-web tests=52 failures=0 · infrastructure tests=37 failures=0
```
**Findings**: Boot 4.2.0 brings OpenTelemetry SDK 1.68 (was 1.62). That SDK returns the API's no-op tracer while
the `SdkTracerProvider` has no span processor, so every span is invalid and `tracer.currentSpan()` is null. The
test built its SDK with `SdkTracerProvider.builder().build()`; it now registers a recording processor. Production
is not affected: `TracingAutoConfiguration.openTelemetry` always adds a `BatchSpanProcessor` — re-checked in the
smoke run (T13, trace id in the request log).
**Warnings**: none new at compile level.
**Skipped**: —
**Services**: none.

## 2026-12-16 18:01 — round 3 (T2 BOM-aligned pins, T3 third-party minors)

**Changed**: `archforge-dependencies/build.gradle.kts`, `archforge-server-admin/build.gradle.kts` (Flyway plugin),
`MetaTableDataExporter.java`, `MetaTableDataImporter.java`,
`archforge-infrastructure/src/main/resources/META-INF/satoken/sa-json-type.list` (new).
**Commands**:
```
$ ./gradlew compileJava compileTestJava checkstyleMain checkstyleTest \
    :archforge-common:archforge-common-jpa:test :archforge-starters:archforge-trace-starter:test     # T2
BUILD SUCCESSFUL in 2m 13s
$ ./gradlew -q :archforge-server-admin:dependencyInsight --dependency flyway-core --configuration runtimeClasspath
org.flywaydb:flyway-core:12.11.0
$ ./gradlew compileJava ...                                                                           # T3, 1st try
MetaTableDataExporter.java:126: 警告: [deprecation] Builder中的build()已过时
MetaTableDataImporter.java:94: 警告: [deprecation] CSVParser中的CSVParser(Reader,CSVFormat)已过时
错误: 发现警告, 但指定了 -Werror
$ ./gradlew test -PexcludeTags=slow                                                                   # T3, 2nd try
AdminApiIntegrationTest > 1.1 登录成功并获取token FAILED      (197 tests completed, 1 failed, 58 skipped)
  logs/error.log: SaJsonConvertException: 无法反序列化的类型：com.lesofn.archforge.common.auth.SystemLoginUser，
                  请先将其注册到 JSON 全局类型白名单
$ ./gradlew :archforge-server-admin:test --tests '*AdminApiIntegrationTest*' -PexcludeTags=slow       # after the fix
tests="59" skipped="0" failures="0" errors="0"
$ ./gradlew spotlessApply compileJava compileTestJava checkstyleMain checkstyleTest && ./gradlew test -PexcludeTags=slow
BUILD SUCCESSFUL in 12s / BUILD SUCCESSFUL in 1m 25s
```
**Findings**:
- commons-csv 1.14 deprecates `CSVFormat.Builder.build()` and the `CSVParser(Reader, CSVFormat)` constructor;
  `-Werror` turns that into a compile error. Now `get()` and `CSVFormat.parse(Reader)`.
- **sa-token 1.46 refuses to rebuild non-whitelisted types from a Redis session** (Jackson default typing behind a
  `PolymorphicTypeValidator`). Admin login failed with `10132` because the session holds a `SystemLoginUser`.
  Whitelisted through sa-token's SPI file `META-INF/satoken/sa-json-type.list` (`BaseLoginUser`, `RoleInfo`,
  `LoginInfo`). Sessions written by 1.45 use the same format and stay readable.
**Warnings**: none blocking.
**Skipped**: springdoc 3.3.0, AWS SDK > 2.60.3 (younger than 7 days).
**Services**: none.

## 2026-12-16 18:15 — round 4 (T4 Redisson 4.8.0)

**Changed**: `archforge-dependencies/build.gradle.kts`, `RedissonAutoConfiguration.java`,
`archforge-infrastructure/build.gradle.kts`, `archforge-server-admin/build.gradle.kts`,
`archforge-server-web/src/test/.../WebCmsApiIntegrationTest.java`.
**Commands**:
```
$ ./gradlew compileJava ...                                   # 1st try
RedissonAutoConfiguration.java:60: 警告: [deprecation] BaseConfig中的setPassword(String)已过时   -> -Werror
$ ./gradlew compileTestJava                                   # 2nd try
WebCmsApiIntegrationTest.java:6: 错误: 程序包com.fasterxml.jackson.databind不存在
OpenApiSpecWriter.java:3: 错误: 程序包com.fasterxml.jackson.databind不存在 (100 errors, incl. dataformat.yaml)
$ ./gradlew :archforge-server-admin:test :archforge-server-web:test      # 3rd try
admin: 256 tests completed, 59 failed — NoClassDefFoundError: com/fasterxml/jackson/datatype/jsr310/JavaTimeModule
web:   52 tests completed, 6 failed  — SaBeanInject: NoClassDefFoundError: com/fasterxml/jackson/databind/JsonSerializer
$ ./gradlew spotlessApply compileJava compileTestJava checkstyleMain checkstyleTest && ./gradlew <starters, infrastructure, web, admin tests>
redisson-starter 5 · lock-starter 1 · cache-starter 3 · infrastructure 37 · server-web 52 · server-admin 333 — 0 failures
```
**Findings**: Redisson 3 depended on Jackson 2 (`jackson-databind`, `jackson-datatype-jsr310`,
`jackson-dataformat-yaml`) and three things were silently living off that:
- sa-token-jackson declares Jackson 2 as *optional* — without it neither application context starts;
- db-scheduler's `JacksonSerializer` (`SchedulerConfig`) needs Jackson 2 + jsr310 at run time;
- the contract writer (`OpenApiSpecWriter`) and four tests compile against Jackson 2 / YAML.
Each user now declares what it uses (versions from the Boot BOM, `jackson-2-bom` 2.21.8). The password moved from
`SingleServerConfig` to `Config` in Redisson 4.
**Warnings**: the password branch has no test (Testcontainers Redis has none) — exercised in the prod smoke (T13)
against a `--requirepass` Redis.
**Skipped**: Redisson 4.9.0 (6 days old).
**Services**: none.

## 2026-12-16 18:18 — round 5 (T5 db-scheduler 17.3.0)

**Changed**: `archforge-dependencies/build.gradle.kts`.
**Commands**:
```
$ (strings of JdbcTaskRepository in 16.12.0 vs 17.3.0)       # same column set; no new column
$ ./gradlew compileJava compileTestJava checkstyleMain checkstyleTest && ./gradlew :archforge-server-admin:test
BUILD SUCCESSFUL in 22s / BUILD SUCCESSFUL in 2m 6s          # 333 tests, 0 failures
  SchedulerJobIntegrationTest, TaskDataSerializerTest (legacy Java rows + JSON round trip) run against the
  Flyway schema in Testcontainers PostgreSQL
```
**Findings**: no schema change, no API change in the code this project uses — not held back.
**Warnings**: none.
**Skipped**: —
**Services**: none.

## 2026-12-16 18:20 — round 6 (T6 OSHI 7.8.2)

**Changed**: `archforge-dependencies/build.gradle.kts`.
**Commands**:
```
$ ./gradlew compileJava compileTestJava checkstyleMain checkstyleTest
BUILD SUCCESSFUL in 59s
$ (throwaway test, deleted) new ServerMonitorService().getServerInfo()
keys=[cpu, memory, jvm, os, disks]  cpu={name=Intel Xeon Processor (Skylake, IBRS), physicalCount=8, ...}
memory={total=15.62 GB, ...}  os={name=GNU/Linux Debian GNU/Linux 13 (trixie) ...}  disks=[{name=/, type=ext4, ...}]
```
**Findings**: OSHI 7 moves to the `jna-jpms` artifacts (5.19.1). The API this project uses is unchanged.
`ServerMonitorService` has no test in the repository — the probe above and the `/admin/server` call in the
smoke run (T15) are the run-time evidence; the gap goes into the audit report.
**Warnings**: none.
**Skipped**: OSHI 7.9.0 (2 days old).
**Services**: none.

## 2026-12-16 18:26 — round 7 (T7 static-analysis toolchain, non-major)

**Changed**: `build.gradle.kts` (Error Prone 2.53.0, NullAway 0.14.4, SpotBugs 4.10.5, JaCoCo 0.8.16, errorprone
plugin 5.2.0, spotbugs plugin 6.5.15, forbiddenapis 3.11, sonarqube 7.6.0.18749), `FlywayConfig.java`,
`BaseDomainEntity.java`.
**Commands**:
```
$ ./gradlew compileJava compileTestJava checkstyleMain checkstyleTest forbiddenApisMain forbiddenApisTest \
    spotbugsMain spotbugsTest --continue
FlywayConfig.java:83: 警告: [PreferCharsetOverload] ...           -> .encoding(Charset.forName(...))
BaseDomainEntity.java:74: 警告: [HashCodeInObjectsHash] ...        -> Objects.hashCode(this.id)
BUILD SUCCESSFUL in 2m 47s                                         # after both fixes
$ ./gradlew :archforge-common:archforge-common-jpa:test :archforge-builtin:archforge-admin-user:test \
    :archforge-module-cms:test :archforge-module-task:test
BUILD SUCCESSFUL in 21s
```
**Findings**: two new Error Prone checks fired; both fixed in code, nothing suppressed. `Objects.hashCode(id)`
returns a different number than `Objects.hash(id)` (no `31 +`); entity hash codes are never stored, so only
in-memory hashing sees it.
**Warnings**: `build.gradle.kts` still switches `UnusedVariable` off because it crashed Error Prone 2.50.0 —
whether 2.53.0 fixed that was not tested here (follow-up).
**Skipped**: Error Prone 2.54.0 (2 days old), OWASP dependency-check plugin 13.1.0 (3 days old).
**Services**: none.

## 2026-12-16 18:32 — round 8 (T8 Checkstyle 14.5.0, Spotless 8.12.0, Shadow 9.6.1)

**Changed**: `build.gradle.kts`, `archforge-cli/build.gradle.kts`, seven Java files reformatted by Spotless,
`MetaTableDefinitionService.java` (one Javadoc line reworded).
**Commands**:
```
$ ./gradlew checkstyleMain checkstyleTest --continue                # Checkstyle 14.5.0
BUILD SUCCESSFUL in 32s    3 x [WARN] MissingSwitchDefault — the same three as in the 10.26.1 baseline log
$ ./gradlew spotlessCheck --continue                                 # Spotless 8.12.0
5 modules: "The following files had format violations"   e.g.  e.getCause()instanceof X  ->  e.getCause() instanceof X
$ ./gradlew spotlessApply && git diff --stat -- '*.java'
7 files changed, 21 insertions(+), 22 deletions(-)
$ ./gradlew spotlessCheck compileJava compileTestJava checkstyleMain checkstyleTest
BUILD SUCCESSFUL in 1m 36s
$ ./gradlew :archforge-cli:build && java -jar archforge-cli/build/libs/archforge-cli.jar --help   # Shadow 9.6.1
BUILD SUCCESSFUL in 30s · "Usage: archforge [-hV] [--mcp] [--verbose] [COMMAND]" · 8 merged META-INF/services files
```
**Findings**: none of the three is held back. The newer Eclipse JDT in Spotless 8 turned
`{@code <dir>/<tableCode>.yaml}` into a five-line Javadoc with a bare `<dir>` line; that sentence is reworded
instead of committing the mangled form.
**Warnings**: none.
**Skipped**: —
**Services**: none.

## 2026-12-16 18:38 — round 9 (T9 Gradle 9.9.3)

**Changed**: `gradle/wrapper/*`, `gradlew`, `gradlew.bat`, the same four files in the `archforge new` template,
`archforge-server-admin/build.gradle.kts:230`.
**Commands**:
```
$ ./gradlew wrapper --gradle-distribution-url https://mirrors.cloud.tencent.com/gradle/gradle-9.9.3-bin.zip   (twice)
$ ./gradlew --version                         -> Gradle 9.9.3, Kotlin 2.4.21, JVM 25.0.3
$ ./gradlew compileJava compileTestJava checkstyleMain checkstyleTest spotlessCheck :archforge-cli:build --warning-mode all
BUILD SUCCESSFUL in 2m 57s
$ ./gradlew help --warning-mode all --stacktrace
The 'val name by registering(Type::class) { }' property delegate syntax has been deprecated ... removed in Gradle 10
    at Build_gradle.<init>(build.gradle.kts:230)                         -> fixed: tasks.register<Exec>("buildMinimalJre")
Using a Project object as a dependency notation has been deprecated. This will fail with an error in Gradle 10.
    at org.graalvm.buildtools.gradle.NativeImagePlugin.createNativeConfigurations(NativeImagePlugin.java:894)
```
**Findings**: the remaining Gradle-10 deprecation is inside the GraalVM native plugin 0.11.5, which this change
does not upgrade (no `native-image` toolchain to verify with). It is a warning on 9.9.3; Gradle 10 will need the
1.x plugin first. `:archforge-server-admin:tasks --all` also prints "Project.getProperties has been deprecated"
from a plugin — not traced.
**Warnings**: as above, non-blocking.
**Skipped**: Gradle 9.9.4 (6 days old).
**Services**: none.

## 2026-12-16 18:43 — round 10 (T10 docs, T11 contract — and springdoc taken back to 3.2.0)

**Changed**: `README.md`, `README.zh-CN.md`, `CLAUDE.md`, `AGENTS.md`, `standard.md`;
`archforge-dependencies/build.gradle.kts` (springdoc 3.2.1 → 3.2.0); `spec.md`, `tasks.md` amended.
**Commands**:
```
$ ./gradlew generateOpenApi                                  # springdoc 3.2.1
:archforge-server-web:exportOpenApi, :archforge-server-admin:exportOpenApi, :generateOpenApi executed
$ git diff --stat spec/openapi.yaml                          -> (empty)
$ ./gradlew -q :archforge-server-admin:dependencyInsight --dependency jackson-databind --configuration testCompileClasspath
tools.jackson.core:jackson-databind:3.2.3   By conflict resolution: between versions 3.2.3, 3.1.8 and 3.1.4
  +--- io.swagger.core.v3:swagger-core:3.0.0 \--- org.springdoc:springdoc-openapi-starter-common:3.2.1
$ (springdoc parent poms)  3.2.0: swagger-core 2.2.55, built on Boot 4.1.2 · 3.2.1: swagger-core 3.0.0, built on Boot 4.2.0
$ (after pinning 3.2.0)    tools.jackson.core:jackson-databind -> 3.1.8 in server-admin and server-web runtimeClasspath
$ ./gradlew compileJava compileTestJava checkstyleMain checkstyleTest generateOpenApi          # springdoc 3.2.0
BUILD SUCCESSFUL in 1m 44s ; git diff spec/openapi.yaml -> 0 lines ; git diff origin/main -- spec/openapi.yaml -> 0 lines
$ npx --yes @redocly/cli@1.34.5 lint spec/openapi.yaml       -> "Your API description is valid."
$ python3 scripts/check-error-codes.py docs/specs/error-codes.md -> OK: 7 ErrorCode enums across modules all documented
```
**Findings**: the T3 commit had moved Jackson 3 from the BOM's 3.1.8 to 3.2.3 through springdoc 3.2.1 →
swagger-core 3.0.0 — against the rule this change set itself ("Boot-managed artifacts never ahead of the BOM").
Jackson serializes every response; springdoc is switched off in prod. So springdoc goes to 3.2.0, the newest
release that leaves Jackson alone. The contract is byte-identical to `origin/main` with both versions, so
`oasdiff breaking` has nothing to compare and was not run.
**Warnings**: springdoc 3.2.0 was built against Boot 4.1.2; it boots and exports on 4.2.0 (both export tests ran).
**Skipped**: `oasdiff` (identical files).
**Services**: none.

## 2026-12-16 18:52 — round 11 (T12 full gate chain)

**Changed**: nothing (`./gradlew spotlessApply` left the tree clean).
**Commands**:
```
$ ./gradlew spotlessApply && git status --short        -> only .agents/changes/*
$ ./gradlew verify                                     # Boot 4.2.0, Gradle 9.9.3, every upgrade in
 ARCHFORGE VERIFY ... [PASS] x5 ... Result: PASS
BUILD SUCCESSFUL in 6m 56s      311 actionable tasks: 154 executed, 157 up-to-date
$ (sum of build/test-results/test/*.xml)               tests=948 skipped=1 failures=0 errors=0   (baseline: 948 / 1 / 0 / 0)
$ ./gradlew publishToMavenLocal                        BUILD SUCCESSFUL in 4s
$ java -jar archforge-cli.jar new scaffold-probe -d $TMP && (cd scaffold-probe && java -jar archforge-cli.jar module new probe)
OK: no project(":archforge-…") in generated Gradle files; id("org.springframework.boot") version "4.2.0";
distributionUrl=…/gradle-9.9.3-bin.zip
$ (cd scaffold-probe && ./gradlew build)               # beyond CI: the generated project against mavenLocal
BUILD SUCCESSFUL in 2m 10s
```
**Findings**: same test count and the same single skipped test as the baseline; 705 warning lines, as before.
**Warnings**: "Deprecated Gradle features were used ... incompatible with Gradle 10" — the GraalVM plugin (round 9).
**Skipped**: `dependencyCheckAnalyze` (no `OWASP_NVD_API_KEY`).
**Services**: none.

## 2026-12-16 19:20 — round 12 (T13 smoke, T14 client gates, T15 end-to-end)

**Changed**: nothing in ArchForge. ArchForgeAdmin / ArchForgeWeb: nothing committed (generated files restored).
**Commands**:
```
$ docker compose -f docker/docker-compose.infra.yml up -d redis          # dev Redis had exited 4 weeks ago
$ java --enable-preview --enable-native-access=ALL-UNNAMED -jar archforge-server-{admin,web}.jar   # dev profile
both /actuator/health = UP after ~28s · Flyway: "Successfully validated 27 migrations", cms 2, task 2, nothing to migrate
request log lines carry a 32-char trace id, e.g. [f094c392f67208a0af5b28ca08a7f010,host-…]
$ python3 /tmp/af_admin_smoke.py                                         # API level, captcha answer read from Redis
login admin: 200 code 0 · getLoginUserInfo, get-async-routes (11), user, role, server (cpu,memory,jvm,os,disks),
monitor/cache-info, dashboard/metrics, chat/config: all http 200 code 0 · no token -> 401
$ /tmp/af_prod_smoke.sh server-admin 8080 8089 ; /tmp/af_prod_smoke.sh server-web 8081 8091    # prod profile,
                                                                         # Redis started with --requirepass
server-admin: livez=200 readyz=200 business-port /actuator/health=404 swagger=404 · mgmt :8089 jvm_ lines=60
              idempotent token via Redisson: {"code":0,…}  · getConfig: captchaOn=True rsaPublicKey=present
server-web:   livez=200 readyz=200 business-port /actuator/health=404 swagger=404 · mgmt :8091 jvm_ lines=60
ArchForgeAdmin $ pnpm install --frozen-lockfile; pnpm typecheck; pnpm test; pnpm build
typecheck 0 · Test Files 9 passed, Tests 33 passed · build ok (21.25 MB)
ArchForgeAdmin $ pnpm gen:api && pnpm exec prettier --write src/types/schema.d.ts && git diff --exit-code   -> identical
ArchForgeWeb   $ pnpm install --frozen-lockfile; pnpm typecheck; pnpm test; pnpm lint; pnpm build; gen:api
typecheck 0 · Test Files 9 passed, Tests 28 passed · lint 0 · build ok ("ƒ Proxy (Middleware)") · gen:api no diff
ArchForgeWeb   $ pnpm --filter @archforge/web exec playwright test --reporter=list     # next start + server-web 4.2.0
✓ home · ✓ articles · ✓ locale · ✓ auth (logs in and out as a registered user)          4 passed (4.0s), 0 skipped
ArchForgeAdmin $ node /tmp/playwright-test-admin-smoke.js                              # Chromium -> Vite :8848 -> :8080
16/16: captcha login, RSA-OAEP password (344 chars on the wire), dashboard, user/role/scheduler/meta-table/
cache/online/operation-log/CMS pages (http 200, code 0), /admin/server, logout, no API >= 400, no console error
```
**Findings**:
- Redisson 4's `Config.setPassword` works against a password-protected Redis (the line changed in round 4).
- Tracing is alive in the real jars (OTel 1.68 with the starter's BatchSpanProcessor).
- **Not caused by the upgrade, found while testing** (all go into the audit report):
  - `POST /web/login` with an unknown user answers HTTP 500 (`EmptyResultDataAccessException: Result must not be
    null`); the admin login answers 10132. A probe on untouched `f9b21a0d` (Boot 4.1.0, separate worktree) throws
    the same exception, so it predates this change.
  - `next dev` (Next 16.4.2) does not apply `apps/web/middleware.ts`: `GET /` is 404 and `/en` has no CSP header,
    so Playwright's `webServer` check never passes. The e2e run used the production build (`next start`), where
    the middleware works (307 → `/en`, CSP nonce).
  - The Admin UI shows a blank page for the menu path `/system/monitor/server/index` (the view is
    `src/views/monitor/server/index.vue`), and its logout never calls `/admin/auth/logout`.
  - `ArchForgeAdmin` `gen:api` output differs from the committed, prettier-formatted `schema.d.ts` by formatting
    only; its CI compares the raw output.
**Warnings**: dev DB has no seeded article and no `ag1` user. The e2e run therefore created web user
`e2e.upgrade.1216` (id 3) and one article (id 1) through the public API — one row more than the spec announced.
The first `next dev` exits 1 with a notice that Next.js 16.4.2 has a known vulnerability; `cdn.playwright.dev`
stalled, Chromium came from npmmirror.
**Skipped**: `dependencyCheckAnalyze` (no NVD key), native image, docker image builds, staging profile.
**Services**: started and stopped — server-admin :8080 (pid 3755343), server-web :8081 (3755346), Vite :8848,
Next :3000, prod-profile runs, container `af-smoke-redis` (removed). Left running: `docker-redis-1` (dev Redis,
was exited before), `docker-postgres-1` (was already up). `archforge-allinone-*` untouched apart from one
`GET /` on :9080 to compare response headers.

## 2026-12-16 19:35 — round 13 (T16 audit report, T17 close-out)

**Changed**: `../codeplans/ArchForge/report/2026-12-16-code-audit.md` (new, 290 lines, Chinese);
`.agents/memory/pitfalls.md`, `pitfalls/build.md`, `pitfalls/auth.md`; `spec.md` status; `tasks.md` statuses.
**Commands**:
```
$ (throwaway test, deleted) MetaTableCrudServiceImpl.list with filter keys "extra.a" and "extra.a<TAB>OR<TAB>1=1<TAB>UNION…--"
jdbc=[… LIKE ?	OR	1=1	UNION	SELECT	password	FROM	sys_user	-- AND main."creator_id" = :dsUid ORDER BY …]
$ (worktree at f9b21a0d, removed) sysUserService.findByUsername("nosuchuser_zz")
findByUsername threw org.springframework.dao.EmptyResultDataAccessException: Result must not be null | boot=4.1.0
```
**Findings**: 8 must-fix, 12 should-fix and 12 minor findings — see the report. Two were reproduced (SQL through
the JSON filter key; unknown account → exception), the rest are read from code; one (role gate) is marked as not
exercised live. None is fixed here.
**Warnings**: held back or left for later, with reasons — GraalVM native plugin (cannot verify), springdoc
3.2.1+ (Jackson ahead of the BOM), everything younger than 7 days (springdoc 3.3.0, Redisson 4.9.0, OSHI 7.9.0,
Error Prone 2.54.0, Gradle 9.9.4, OWASP plugin 13.1.0, AWS SDK > 2.60.3), ArchForgeDocs version strings.
**Skipped**: —
**Services**: none running from this change except the dev Redis container (see round 12).

## 2026-12-16 19:40 — round 14 (push and CI)

**Changed**: `tasks.md` (T17 done).
**Commands**:
```
$ git push origin main                       f9b21a0d..b24ad95d  main -> main        (15 commits)
$ (codeplans) git push                       c060dac..71d39ac    main -> main        (audit report)
$ gh run list  (head b24ad95d)               Build = success · CI = success · Push on main = success
```
**Findings**: CI on `main` is green for the pushed head.
**Warnings**: none.
**Skipped**: —
**Services**: none.

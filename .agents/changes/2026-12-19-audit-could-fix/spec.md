# Spec: fix the could-fix findings (21–32) of the 2026-12-16 audit + server-web sa-token DAO rebinding

Date: 2026-12-19 · Status: done 2026-12-20 (approved 2026-12-19)

## Background & Goals

Findings 1–8 (`.agents/changes/2026-12-16-audit-must-fix/`) and 9–20 (`.agents/changes/2026-12-17-audit-should-fix/`) are fixed and verified. This plan covers the remaining 12 findings (21–32) from `../codeplans/ArchForge/report/2026-12-16-code-audit.md`, plus the server-web test `SaTokenDaoRebinder` follow-up noted in the audit handoff.

## Current State (verified in code; every claim cites file + Class.method)

| # | Finding | Where |
|---|---------|-------|
| 21 | `isRepeatSubmit` performs a non-atomic get-then-set so concurrent duplicate requests both pass; anonymous requests omit the token header and all share one key per URI | `archforge-infrastructure/.../frame/interceptor/RepeatSubmitInterceptor.java` (`RepeatSubmitInterceptor.isRepeatSubmit`) |
| 22 | `WebAuthInterceptor.preHandle` returns `true` immediately for `/web/file/**` without populating `LoginContext`, so `WebFileController.canDownload` always sees `userId == null` and never allows an authenticated uploader to download a private file | `archforge-server-web/.../interceptor/WebAuthInterceptor.java` (`WebAuthInterceptor.preHandle`), `archforge-server-web/.../controller/WebFileController.java` (`WebFileController.canDownload`) |
| 23 | `ApiSignInterceptor.preHandle` writes the nonce to Redis (`setIfAbsent`) before verifying the HMAC signature, allowing unauthenticated nonce pollution; the signed payload (`appKey + timestamp + nonce + body`) omits HTTP method and request URI | `archforge-infrastructure/.../security/sign/ApiSignInterceptor.java` (`ApiSignInterceptor.preHandle`) |
| 24 | `@ApiSign`, `@Idempotent`, and `@DistributedLock` (~920 lines total) have zero production callers in this repo; meanwhile `/admin/idempotent/token` is listed in `AdminSaTokenConfig.PUBLIC_PATHS`, letting unauthenticated callers flood Redis with token keys | `archforge-server-admin/.../config/AdminSaTokenConfig.java` (`PUBLIC_PATHS`), `archforge-infrastructure/.../security/idempotent/IdempotentTokenController.java` (`IdempotentTokenController.token`) |
| 25 | `IdempotentAspect.resolveUserId` reads `originRequest.getRemoteAddr()` instead of `ScopedValueContext.getClientIp()` and does not recognize logged-in web users (`LoginContext.getWebUserId()`) | `archforge-infrastructure/.../aspect/IdempotentAspect.java` (`IdempotentAspect.resolveUserId`) |
| 26 | `PinnedLoaderJavaDeserializer.deserialize` resolves arbitrary classes via `ObjectInputStream.resolveClass` with no `ObjectInputFilter` or class allowlist (and uses `var`) | `archforge-server-admin/.../service/scheduler/PinnedLoaderJavaDeserializer.java` (`PinnedLoaderJavaDeserializer.deserialize`) |
| 27 | `FileController.deleteFile` deletes the storage object before the DB row (leaving dangling DB rows if DB delete fails); `S3FileStorageService.ensureBucketExists` catches every `Exception` and attempts `createBucket`, masking auth/network failures | `archforge-server-admin/.../controller/file/FileController.java` (`FileController.deleteFile`), `archforge-infrastructure/.../file/S3FileStorageService.java` (`S3FileStorageService.ensureBucketExists`) |
| 28 | `LoginService.decryptPassword` rejects plaintext fallback only on `prod` (`environment.matchesProfiles("prod")`), leaving `staging` accepting plaintext passwords | `archforge-server-admin/.../service/login/LoginService.java` (`LoginService.decryptPassword`) |
| 29 | `TokenService.refreshToken(SystemLoginUser)` is an empty method with zero callers (and `appForgeConfig` is unused); `DemoSchedulerJobBean` is always registered as a Spring bean and listed in `application.yaml`, so it ships into `staging`/`prod` | `archforge-server-admin/.../service/login/TokenService.java` (`TokenService.refreshToken`), `archforge-server-admin/.../service/scheduler/DemoSchedulerJobBean.java`, `archforge-server-admin/src/main/resources/application.yaml` |
| 30 | `XssRequestWrapper` overrides `getHeader` but not `getHeaders`; sanitizing `<`/`>` across every parameter mutates legitimate search inputs such as `"a<b"` | `archforge-infrastructure/.../web/XssRequestWrapper.java` (`XssRequestWrapper.getHeader`) |
| 31 | Error Prone `UnusedVariable` was turned off because of a crash in 2.50.0; the build now uses 2.53.0 | `build.gradle.kts:204-206` |
| 32 | GraalVM native plugin `0.11.5` uses APIs deprecated for Gradle 10 | `archforge-server-admin/build.gradle.kts` / `archforge-server-web/build.gradle.kts` / root plugin versions |
| Bonus | `server-web` integration tests lack the `SaTokenDaoRebinder` `SmartLifecycle` bean that `server-admin` already has, leaving test-order sensitivity against stopped Testcontainers Redis contexts | `archforge-server-web/src/test/...` vs `archforge-server-admin/src/test/.../SaTokenDaoRebinder.java` |

## Scope

### In (one commit per logical task, TDD wherever behaviour changes)

- **21 (Atomic `@RepeatSubmit` + client-IP fallback)**:
  - Add `RedisUtil.setIfAbsent(String key, T value, long timeout, TimeUnit unit)` delegating to `redisTemplate.opsForValue().setIfAbsent(...)`.
  - Key `RepeatSubmitInterceptor` by `repeat:submit:<uri>:<identity>:<sha256(params)>` and claim it atomically with `setIfAbsent(key, "1", annotation.interval(), TimeUnit.MILLISECONDS)`.
  - Derive `<identity>` from the configured token header when present; otherwise fall back to `ScopedValueContext.getClientIp()`, then `request.getRemoteAddr()`.
- **22 (Optional auth population for public `/web/file/{fileId}`)**:
  - In `WebAuthInterceptor.preHandle`, populate `LoginContext` whenever `StpWebUtil.isLogin()` is true even on public paths (without rejecting anonymous callers when not logged in), while `afterCompletion` always clears `LoginContext`.
  - Verify via test that: public file downloads anonymously; private file downloads for its uploader (200) and returns 404 for anonymous callers or other authenticated users.
- **23 (`ApiSignInterceptor` verification order + method/path binding)**:
  - Compute and verify the HMAC signature (`constantTimeEquals`) **before** calling `nonceBucket.setIfAbsent(...)`, so invalid signatures never consume nonces or write to Redis.
  - Bind HTTP method and request target (`method + "\n" + uri + (query != null ? "?" + query : "") + "\n" + appKey + "\n" + timestamp + "\n" + nonce + "\n" + body`) into the signed payload so a signature cannot be replayed against another endpoint or method.
- **24 (`@ApiSign` / `@Idempotent` / `@DistributedLock` + `/admin/idempotent/token`)**:
  - Per owner's choice in Open Questions (default **A**: keep reusable framework capabilities, remove `/admin/idempotent/token` from `AdminSaTokenConfig.PUBLIC_PATHS`, add `@RateLimit` on `IdempotentTokenController.token`, and check OpenAPI contract).
- **25 (`IdempotentAspect` identity resolution)** *(if #24 keeps `@Idempotent`)*:
  - Resolve identity in order: `admin:<id>` (`LoginContext.findAdminUser()`) → `web:<id>` (`LoginContext.getWebUserId()`) → `ip:<ScopedValueContext.getClientIp()>` → `ip:<originRequest.getRemoteAddr()>` → `anonymous`.
- **26 (`PinnedLoaderJavaDeserializer` strict class allowlist)**:
  - Enforce an `ObjectInputFilter` (depth/references/array bounds) and explicit class allowlist in `resolveClass` permitting only `JobInvocationData`, `com.github.kagkarlsson.scheduler.task.schedule.*` (and its internal cron classes required to deserialize `CronSchedule` / `FixedDelay` / `Daily`), `java.lang.Long` / `Number` / `String` / `Enum`, and `java.time.ZoneId` / `ZoneOffset` / `Ser` (exact minimal set verified by round-trip test with real `Schedules.cron(...)` and rejection test with `java.util.HashMap` / `java.util.PriorityQueue`).
  - Replace `var` with explicit types per `CLAUDE.md`.
- **27 (File delete ordering + S3 bucket-missing detection)**:
  - `FileController.deleteFile`: delete DB row first (`fileService.deleteById(fileId)`), then delete from `fileStorageService`; if storage deletion throws, log a warning with `fileId` and `storagePath` rather than leaving a dangling DB record or failing an already-committed DB delete.
  - `S3FileStorageService.ensureBucketExists`: create the bucket only on `NoSuchBucketException` or `S3Exception` with HTTP status 404; rethrow 403/network/other errors directly.
- **28 (`LoginService` rejects plaintext password fallback in `staging`)**:
  - Change `environment.matchesProfiles("prod")` to `environment.matchesProfiles("prod", "staging")` in `LoginService.decryptPassword`; update comment and `docs/specs/security.md`.
- **29 (`TokenService` dead code + `DemoSchedulerJobBean` profile gate)**:
  - Remove unused `TokenService.refreshToken(SystemLoginUser)` and unused `appForgeConfig` field.
  - Annotate `DemoSchedulerJobBean` with `@Profile({"dev", "test"})` and move `allowed-job-beans: demoSchedulerJob` from `application.yaml` to `application-dev.yaml` and `application-test.yaml` so `staging`/`prod` never ship or allow the demo bean by default.
- **30 (`XssRequestWrapper.getHeaders` + sanitization scope)**:
  - Per owner's choice in Open Questions (default **A**: override `getHeaders(String)` to sanitize all values, preserving existing parameter sanitization contract).
- **31 (Re-enable Error Prone `UnusedVariable`)**:
  - Re-enable `UnusedVariable` in `build.gradle.kts` under Error Prone 2.53.0; clean up any real unused variables uncovered by compilation, or keep it off with an updated 2.53.0 note if the upstream crash still reproduces.
- **Bonus (`server-web` `SaTokenDaoRebinder`)**:
  - Add `SaTokenDaoRebinder` (`SmartLifecycle`) to `archforge-server-web/src/test/` mirroring `archforge-server-admin`.

### Out

- **#32 (GraalVM native plugin `0.11.5`)**: deferred until Gradle 10 upgrade (no `native-image` toolchain installed on this machine to verify).
- **Duplicate `RequestLogFilter` naming**: keep existing class names to avoid breaking downstream starter imports; document clearly if needed.
- **Admin/Web shared `sys_user` table login boundary**: product-level behaviour unchanged unless owner requests separation.
- `ArchForgeAdmin` / `ArchForgeWeb` / `ArchForgeDocs` changes.

## Data & API Changes

- **API / Contract**:
  - Under #24 Option A: `/admin/idempotent/token` requires an authenticated admin session (401 when anonymous) and is rate-limited; OpenAPI regenerated via `./gradlew generateOpenApi` and committed if changed.
  - Under #24 Option B: `/admin/idempotent/token` and `/web/idempotent/token` removed; OpenAPI regenerated.
  - Under #23: `ApiSignInterceptor` signature payload format changes (adds HTTP method and URI/query); breaking only for external callers using `@ApiSign` (currently zero callers in this repo).
- **DB**: none.
- **Config**: `arch-forge.scheduler.allowed-job-beans` default moves out of base `application.yaml` into `application-dev.yaml` and `application-test.yaml`.
- **Docs**: update `AGENTS.md` Breaking Changes and `docs/specs/security.md` where security behaviour changes (#23, #24, #28, #29).

## Risks

- **#23**: Changing the `ApiSign` payload breaks any out-of-repo client that depended on the old unsigned-method/path format (recorded in `AGENTS.md` Breaking Changes).
- **#26**: Overly narrow deserialization allowlist could fail to read legacy `scheduled_tasks.task_data` Java-serialized rows using other `Schedule` subtypes; mitigated by testing round-trip against the db-scheduler `Schedule` types used by ArchForge (`CronSchedule`, `FixedDelay`, `Daily`).
- **#29**: Any existing `staging`/`prod` deployment that relied on `demoSchedulerJob` being allowed by default will need explicit `arch-forge.scheduler.allowed-job-beans` config (intended — demo beans must not run in prod).
- **#31**: Enabling `UnusedVariable` under `-Werror` may surface unused locals across multiple modules; keep fixes strictly local and verified per module.
- Rollback: one commit per task.

## Open Questions

- [x] **#24** → owner chose **A** (keep reusable framework capabilities, remove `/admin/idempotent/token` from `AdminSaTokenConfig.PUBLIC_PATHS`, add `@RateLimit`, and fix #23 & #25).
- [x] **#30** → owner chose **A** (override `XssRequestWrapper.getHeaders(String)` to sanitize every value, keeping existing parameter sanitization intact).
- [x] **Commit/push preference** → owner: approved to implement and push straight to `main` after full `./gradlew verify` + boot smoke.

## HARD-GATE Confirmations

- [x] Contract-sync rule planned (`./gradlew generateOpenApi` + diff check in final task)
- [x] No deleted-API resurrection
- [x] Verification matrix planned (`tasks.md` Verify column; full `./gradlew verify` + `server-admin` and `server-web` boot checks)

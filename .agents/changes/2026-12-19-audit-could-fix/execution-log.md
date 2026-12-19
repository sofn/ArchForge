# Execution Log: audit could-fix 21–32 + server-web sa-token DAO rebinding

## 2026-12-19 ~ 2026-12-20 — T1–T12 complete

### Commits (all on `main`)

| Task | Commit | Summary |
|------|--------|---------|
| Plan | `b493b935` | `docs(changes): plan the fixes for audit findings 21-32 and server-web DAO rebinding` |
| T1 (Bonus) | `999667fd` | `test(web): rebind sa-token static DAO on server-web test context start` |
| T2 (#21) | `232e2d72` | `fix(infrastructure): make RepeatSubmit atomic and isolate anonymous requests by client IP` |
| T3 (#22) | `08af40ce` | `fix(web): populate LoginContext on public web requests when logged in for private file downloads` |
| T4 (#23) | `c52aabc4` | `fix(security)!: ApiSign verifies HMAC before claiming nonce and binds HTTP method and target` |
| T5 (#24, #25) | `cd97e841` | `fix(security)!: require auth and rate limit on idempotent token endpoint; resolve web user and client IP in IdempotentAspect` |
| T6 (#26) | `f07a6f49` | `fix(security): enforce class allowlist and ObjectInputFilter in PinnedLoaderJavaDeserializer` |
| T7 (#27) | `1e8077e0` | `fix(file): delete DB row before storage object and create S3 bucket only on 404` |
| T8 (#28) | `f480dd93` | `fix(auth): reject plaintext password fallback on staging as well as prod` |
| T9 (#29) | `49e55198` | `chore(admin): remove empty TokenService.refreshToken and restrict DemoSchedulerJobBean to dev/test` |
| T10 (#30) | `e3cf4d5c` | `fix(infrastructure): sanitize multi-valued headers in XssRequestWrapper.getHeaders` |
| T11 (#31) | `a2973273` | `build(errorprone): re-enable UnusedVariable on 2.53.0 and remove unused fields and parameters` |
| T12 (Close-out) | (this commit) | `AGENTS.md` Breaking Changes + `spec.md` / `tasks.md` / `execution-log.md` |

### TDD & Per-Task Verification Evidence

- **T1**: `./gradlew :archforge-server-web:spotlessApply :archforge-server-web:test` → `BUILD SUCCESSFUL in 1m 41s`.
- **T2 (#21)**: RED (`RepeatSubmitInterceptorTest` 2/2 failed against old get-then-set) → GREEN (`./gradlew :archforge-infrastructure:spotlessApply :archforge-infrastructure:spotbugsMain :archforge-infrastructure:test --tests '*RepeatSubmit*'` → `BUILD SUCCESSFUL`).
- **T3 (#22)**: RED (`WebAuthInterceptorTest.populatesWebUserOnPublicFileDownloadWhenLoggedIn` failed) → GREEN (`./gradlew :archforge-infrastructure:spotlessApply :archforge-server-web:spotlessApply :archforge-server-web:spotbugsMain :archforge-server-web:test --tests '*WebAuthInterceptorTest*' --tests '*WebFile*'` → `BUILD SUCCESSFUL`, including Testcontainers `WebFileDownloadIntegrationTest`).
- **T4 (#23)**: RED (`ApiSignInterceptorTest` 4/10 failed: invalid signature consumed nonce, target not bound) → GREEN (`./gradlew :archforge-infrastructure:spotlessApply :archforge-server-admin:spotlessApply :archforge-infrastructure:spotbugsMain :archforge-server-admin:test --tests '*ApiSignInterceptorTest*'` → `BUILD SUCCESSFUL`).
- **T5 (#24, #25)**: RED (`AdminPublicPathConsistencyTest` + `IdempotentAspectTest` 3/9 failed) → GREEN (`./gradlew ... :archforge-server-admin:test --tests '*IdempotentAspectTest*' --tests '*AdminPublicPathConsistencyTest*' --tests '*AdminPermissionCoverageTest*'` → `BUILD SUCCESSFUL`).
- **T6 (#26)**: RED (`PinnedLoaderJavaDeserializerTest.rejectsDisallowedClassesBeforeInstantiation` failed) → GREEN (`./gradlew :archforge-server-admin:spotlessApply :archforge-server-admin:spotbugsMain :archforge-server-admin:test --tests '*PinnedLoaderJavaDeserializerTest*'` → `BUILD SUCCESSFUL`, verified Cron/FixedDelay/Daily round-trip and HashMap/PriorityQueue rejection).
- **T7 (#27)**: RED (`S3FileStorageServiceTest` 2/4 failed, `FileControllerDeleteTest` 3/3 failed) → GREEN (`./gradlew ... :archforge-infrastructure:test --tests '*S3FileStorageServiceTest*' :archforge-server-admin:test --tests '*FileControllerDeleteTest*' --tests '*FileControllerPageSizeTest*'` → `BUILD SUCCESSFUL`).
- **T8 (#28)**: RED (`LoginServiceTest.decryptPassword_StagingUndecryptable_IsAWrongPassword` failed) → GREEN (`./gradlew :archforge-server-admin:spotlessApply :archforge-server-admin:spotbugsMain :archforge-server-admin:test --tests '*LoginServiceTest*'` → `BUILD SUCCESSFUL`).
- **T9 (#29)**: `./gradlew :archforge-server-admin:spotlessApply :archforge-server-admin:spotbugsMain :archforge-server-admin:test --tests '*TokenServiceTest*' --tests '*ScheduledJobServiceTest*' --tests '*SchedulerJobIntegrationTest*' --tests '*DeploymentArtifactsConsistencyTest*'` → `BUILD SUCCESSFUL`.
- **T10 (#30)**: RED (`XssRequestWrapperTest.sanitizesAllValuesReturnedByGetHeaders` failed) → GREEN (`./gradlew :archforge-infrastructure:spotlessApply :archforge-infrastructure:spotbugsMain :archforge-infrastructure:test --tests '*Xss*'` → `BUILD SUCCESSFUL`).
- **T11 (#31)**: Removed `check("UnusedVariable", OFF)` in `build.gradle.kts`; Error Prone 2.53.0 no longer crashes and surfaced real unused variables/parameters/fields across 6 main files + 4 test files; cleaned up and verified `./gradlew spotlessApply compileJava compileTestJava checkstyleMain checkstyleTest` → `BUILD SUCCESSFUL`.

### Full Gate & Smoke Verification (T12)

1. **Contract sync**:
   ```
   ./gradlew generateOpenApi && git diff --stat spec/openapi.yaml
   ```
   Result: `BUILD SUCCESSFUL in 53s`, zero diff on `spec/openapi.yaml`.

2. **Full verification**:
   ```
   ./gradlew verify
   ```
   Result:
   ```
   ============================================================
    ARCHFORGE VERIFY
    [PASS] compile + spotless
    [PASS] checkstyle + errorprone/nullaway + spotbugs
    [PASS] forbiddenapis (incl. test-skip annotation ban)
    [PASS] unit + integration tests
    [PASS] archunit contract + coverage floors
    Result: PASS
   ============================================================
   BUILD SUCCESSFUL in 3m 57s
   ```

3. **Real boot smoke (dev profile, built jars)**:
   - Started `archforge-server-admin.jar` (PID/PGID `4180922`, port 8080) and `archforge-server-web.jar` (PID/PGID `4180923`, port 8081), both stopped cleanly via `trap` after verification:
     - `GET :8080/livez` → `200`
     - `GET :8080/admin/auth/getConfig` → `200`
     - `GET :8080/admin/idempotent/token` (anonymous) → `401` (`application/problem+json`)
     - `GET :8081/livez` → `200`
     - `GET :8081/web/articles` → `200`
     - `GET :8081/web/idempotent/token` (anonymous) → `401` (`{"code":401,"title":"Unauthorized",...}`)

### Deferred / Out of Scope

- **#32**: GraalVM native plugin `0.11.5` Gradle 10 deprecation warnings — deferred until Gradle 10 upgrade (no `native-image` binary locally to verify).
- Duplicate `RequestLogFilter` naming and shared `sys_user` admin/web login boundary remain unchanged by design.

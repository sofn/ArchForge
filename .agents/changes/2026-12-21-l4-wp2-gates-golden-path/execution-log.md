# Execution Log: WP-2 gates and golden path

## 2026-12-21 — round 1

**Changed**:
- ADR-0015/ADR-0016 and index rows; `scripts/fixtures/oasdiff/{base,breaking}.yaml`;
  `spec/breaking-changes-accepted.md`.
- `.github/workflows/ci.yml`: job env `OASDIFF_VERSION=1.42.0` / `DIFF_COVER_VERSION=12.0.0`; `Resolve comparison
  base` step; diff-coverage gate keyed off `steps.base.outputs.sha`; pinned checksum-verified oasdiff install;
  `Contract gate self-test`; contract diff uses `--fail-on ERR --err-ignore`.
- `archforge-module-task`: `internal/repository/TaskDao` → `internal/dao/TaskRepository`; docs naming/governance.
- `ArchitectureTest`: ARCH-015 universal `*Repository` in `internal.dao`; ARCH-005/008 from `domainModuleRoots()`;
  ARCH-016 `noFieldInjection`. Added `ModuleWiringConsistencyTest`.
- `checkstyle.xml` `MatchXpath` var ban; root `build.gradle.kts` hutool resolution guard; fixed 5 `var` uses in
  `ScopedValueContextTest`, `XdbManagerTest`, `MetaTableTransactionIntegrationTest`; `ServerController` uses
  `ObjectProvider<ServerMonitorService>` constructor injection.
- `scripts/coverage-ratio.py`, `.agents/commands/archive.md` ratchet step, `.agents/memory/decisions.md`.

**Commands**:
```
$ /tmp/oasdiff breaking --fail-on ERR scripts/fixtures/oasdiff/base.yaml scripts/fixtures/oasdiff/breaking.yaml
1 changes: 1 error, 0 warning, 0 info
error [api-path-removed-without-deprecation] ...
selftest-exit=1

$ curl -sIL .../v1.42.0/oasdiff_1.42.0_linux_amd64.tar.gz | grep ^HTTP | tail -1
HTTP/2 200
$ curl -sL .../v1.42.0/checksums.txt | grep linux_amd64.tar.gz
38e86350... oasdiff_1.42.0_linux_amd64.tar.gz
# PyPI diff-cover: 12.0.0 uploaded 2026-12-04 (17d at 2026-12-21)

$ ./gradlew :archforge-module-task:compileJava :archforge-module-task:checkstyleMain :archforge-module-task:test
BUILD SUCCESSFUL in 18s

$ ./gradlew :archforge-server-admin:test --tests '*ArchitectureTest*' --tests '*ModuleWiringConsistencyTest*' --tests '*ModulithIntegrationTest*' --tests '*NullMarkedPackageTest*' -PexcludeTags=slow
BUILD SUCCESSFUL in 24s

# negative probe ARCH-008 (added task/domain/Probe.java)
ArchitectureTest > domainModulesOnlyContainApiAndInternal() FAILED
probe1-exit=1

# negative probe wiring (removed task from scanBasePackages)
ModuleWiringConsistencyTest > everyBusinessModuleIsAssembledIntoServerAdmin() FAILED
expected: <[]> but was: <[archforge-module-task: add "com.lesofn.archforge.task" to Application.scanBasePackages]>
probe2-exit=1

$ ./gradlew checkstyleMain checkstyleTest --continue   # with MatchXpath rule, before fixes
5 errors "Do not use 'var' — write the explicit type." (3 files)
exit=1

$ ./gradlew :archforge-server-admin:test --tests '*ArchitectureTest*'  # before ServerController fix
ArchitectureTest > noFieldInjection() FAILED
Field <...ServerController.serverMonitorService> is annotated with @Autowired
16 tests completed, 1 failed

$ ./gradlew :archforge-server-admin:test --tests '*ArchitectureTest*' --tests '*ServerMonitor*' -PexcludeTags=slow
BUILD SUCCESSFUL in 24s

$ python3 scripts/coverage-ratio.py --self-test
self-test ok
$ python3 scripts/coverage-ratio.py archforge-module-task
0.79
```
**Findings**: oasdiff 1.42.0 asset name is `oasdiff_1.42.0_linux_amd64.tar.gz` and its checksum is present in
`checksums.txt`; the self-test fails with exit 1 as required. The hu-tool resolution guard did not break dependency
resolution (`testRuntimeClasspath` resolves). `js-yaml` parses `ci.yml`.
**Warnings**: pre-existing Checkstyle warning in `MetaTableDdlMatrixIntegrationTest.java` (unrelated, non-blocking).
**Skipped**: CI negative validation of the contract gate requires the pushed PR branch (performed at PR stage; see
final report).
**Services**: none.

## Metrics at archive

| Metric (since 2026-12-01) | Value |
|---|---|
| Commits | 128 |
| Fix share | 57/128 (44%) |
| Reverts | 0 |
| Traced commits | 1/128 (0%) |
| Commits per change | 1 |
| Changes done | 16 |
| Reviewed changes | 6/16 |
| Tier mix | T2: 6, unset: 10 |

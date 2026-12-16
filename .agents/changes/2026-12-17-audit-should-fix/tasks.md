# Tasks: audit should-fix 9–20

Each behaviour task: failing test first, then the fix, then the module floor. One commit per task.

| # | Task | Files | Verify | Status |
|---|------|-------|--------|--------|
| T1 | 10 — username from any valid e-mail | `WebAuthController.generateUsername`; `WebAuthControllerTest` (`john+test@x.com`, `a@x.com`) | `./gradlew :archforge-server-web:test` | in_progress |
| T2 | 16 — no e-mail oracle | `WebAuthController.forgotPassword`, `sendVerificationCode`; `WebAuthControllerTest` | same | pending |
| T3 | 11 — refresh-token lifetime, atomic use, stored per user | `WebRefreshTokenService`, `ArchForgeProperties.Token`; `WebRefreshTokenServiceTest` | same | pending |
| T4 | 9 — password change revokes sessions; one password rule | `WebAuthController`, `WebUserController`, `WebChangePasswordRequest`, `AdminUserServiceImpl.resetPassword`; integration test "old token is 401 after reset" | `:archforge-server-web:test :archforge-server-admin:test` | pending |
| T5 | 13 — scheduler allow-list fails closed | `SysScheduledJobServiceImpl.validateInput`, `ReflectionJobHandler.run`; tests for the empty list and the run-time check | `:archforge-builtin:archforge-admin-user:test :archforge-server-admin:test --tests '*Scheduler*'` | pending |
| T6 | 14 — page size and per-row queries | `WebCmsController`, `FileController`, CMS service batch lookups; tests: `pageSize=100000` → 100 rows max, `pageSize=0` → 200 | `:archforge-server-web:test :archforge-server-admin:test :archforge-module-cms:test` | pending |
| T7 | 18 — log levels | `ErrorExceptionHandle`, `DbSchedulerJobRuntime.cancelSchedule`; `ErrorExceptionHandleTest` (captured log level) | `:archforge-infrastructure:test :archforge-server-admin:test` | pending |
| T8 | 12 — as chosen | A: `AdminPermissionCoverageTest` (every admin handler has `@SaCheckPermission` or is on an explicit public/self list), then remove the 20 class annotations; integration test "role with `system:user:list` lists users, without it 403"; B: `docs/specs/security.md` only | `:archforge-server-admin:test` | pending |
| T9 | 15 — as chosen | `ChatAiService` (+ Redis store for B), README; `ChatAiServiceTest` | `:archforge-server-admin:test --tests '*Chat*'` | pending |
| T10 | 17 — as chosen | A: Dockerfiles + compose + `DeploymentArtifactsConsistencyTest`; B: zone property + call sites | `:archforge-server-admin:test --tests '*Deployment*'` (A) / `./gradlew test -PexcludeTags=slow` (B) | pending |
| T11 | 20 — `ServerMonitorServiceTest` | new test | `:archforge-server-admin:test --tests '*ServerMonitor*'` | pending |
| T12 | 19 — documents and one Boot version | README ×2, `docs/architecture.md`, `CLAUDE.md`, `standard.md`, `repos.yaml`, `gradle.properties` + 8 build files + CLI template | `./gradlew help`; `rg` for the old statements; scaffold gate | pending |
| T13 | Full gates, smoke, close-out | `execution-log.md`, audit report status | `./gradlew verify`; `generateOpenApi` + diff; both jars boot (dev); push; CI green | pending |

Status values: `pending` / `in_progress` / `done` / `blocked(<reason>)`

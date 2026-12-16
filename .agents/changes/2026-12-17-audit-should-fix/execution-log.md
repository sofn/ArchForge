# Execution Log: audit should-fix 9–20

Append-only. One block per work round. Never rewrite earlier entries.

## 2026-12-16 — round 1 (T1–T7: findings 10, 16, 11, 9, 13, 14, 18)

**Changed**: `WebAuthController`, `WebUserController`, `WebChangePasswordRequest`, `WebRefreshTokenService`,
`UserSessionRevoker` (new, infrastructure), `ArchForgeProperties.Token.refreshTimeout`, `AdminUserServiceImpl`,
`SysScheduledJobService(+Impl)`, `ReflectionJobHandler`, `WebCmsController`, `CmsArticleService(+Impl)`,
`CmsArticleRepository`, `SysFileService(+Impl)`, `FileController`, `ErrorExceptionHandle`, `DbSchedulerJobRuntime`;
tests added or extended next to each.
**Commands** (every test was run and seen failing before its fix):
```
RED  WebAuthControllerTest.usernameIsBuiltFromAnyValidEmail — AssertionFailedError
RED  WebAuthControllerTest.forgotPasswordDoesNotSayWhetherTheAddressIsRegistered — WebAuthException
RED  WebRefreshTokenServiceTest — lifetime (WantedButNotInvoked), one-step use, revoke
RED  PasswordChangeRevokesSessionsIntegrationTest — weak password accepted (line 50)
RED  AdminUserServiceTest.resetPasswordEncodesBeforeDelegating — revokeAll not called; UserSessionRevokerTest
RED  SysScheduledJobServiceImplTest.anEmptyAllowListAllowsNothing; ReflectionJobHandlerTest — NeverWantedButInvoked (getBean)
RED  WebCmsControllerTest.pageSizeIsCapped / aPageLooksUpItsCategoriesAndCoversOnce; FileControllerPageSizeTest — IllegalArgumentException
RED  ErrorExceptionHandleLogLevelTest (business error, validation) — expected WARN; DbSchedulerJobRuntimeTest — WARN captured
GREEN after each fix: module floor + ./gradlew :archforge-infrastructure:test :archforge-server-web:test :archforge-server-admin:test
     (+ :archforge-module-cms:test :archforge-builtin:archforge-admin-user:test where touched) — BUILD SUCCESSFUL each time
```
**Findings**:
- The admin reset must also end C-end sessions (one `sys_user` table, two processes), so the revocation lives in
  infrastructure (`UserSessionRevoker`) and owns the refresh-token key names; `WebRefreshTokenService` uses them.
- `DbSchedulerJobRuntimeTest` first passed without the fix: `Logger.addAppender` resets the level set before it, so
  the WARN never reached the capture. Level is now set after `addAppender`; the test was then seen red.
- Refresh tokens issued before this change are not in the per-user index: they keep working until they expire and
  are **not** revoked by a password change (the spec said they would stop working — they do not).
**Warnings**: the page-size clamp is inline (`Math.clamp(pageSize, 1, 100)`, as `MetaTableController` does), not a
shared helper as the spec said. `POST /web/user/change-password` now ends the caller's own session too.
**Skipped**: —
**Services**: none.

## 2026-12-17 — round 2 (T8–T13: findings 12, 15, 17, 20, 19; gates, smoke)

**Changed**: 20 controllers (class-level `@SaCheckRole` removed; `TaskController` gets `task:*`),
`AdminPermissionCoverageTest` (rewritten), `RolePermissionIntegrationTest`, `SaTokenDaoRebinder` (test scope);
`ChatAiService` + `ChatSessionStoreIntegrationTest`; four Dockerfiles, three compose files, `ContainerTimeZoneTest`;
`ServerMonitorServiceTest`; `gradle.properties`, `settings.gradle.kts`, eight build files,
`SpringBootVersionSingleSourceTest`; README ×2, `docs/architecture.md`, `docs/specs/security.md`, `CLAUDE.md`,
`standard.md`, `repos.yaml`, `AGENTS.md`, pitfalls; `spec/openapi.yaml` (regenerated).
**Commands**:
```
RED  AdminPermissionCoverageTest — 19 controllers with a class-level @SaCheckRole; TaskController#{list,create,update,delete,start,complete,cancel} without a permission
RED  RolePermissionIntegrationTest — POST /admin/user as a role holding system:user:list: expected 200 but was 403
     after removing the gate: 5 other integration tests failed with login 10132 —
     "LettuceConnectionFactory has been STOPPED" (sa-token's static DAO bound to a paused test context; the new
     test class changed the order contexts are created in) -> SaTokenDaoRebinder in src/test; all green
RED  ChatSessionStoreIntegrationTest — other instance: session not found; 21 sessions kept; 101 messages kept
RED  ContainerTimeZoneTest; SpringBootVersionSingleSourceTest (both cases)
$ docker run --rm [-e TZ=Asia/Shanghai] --entrypoint sh archforge:allinone -c '… java /tmp/Z.java'
run with []: UTC Z          run with [-e TZ=Asia/Shanghai]: Asia/Shanghai +08:00
$ ./gradlew help                              # 1st: plugin artifact …:spring-boot-gradle-plugin:null -> resolutionStrategy uses the property
$ ./gradlew publishToMavenLocal :archforge-cli:build && archforge new scaffold-probe && (cd scaffold-probe && ./gradlew build)   -> 0 / 0
$ ./gradlew spotlessApply && git status --short   -> only tasks.md
$ ./gradlew verify
 ARCHFORGE VERIFY … Result: PASS   BUILD SUCCESSFUL in 3m 18s   tests=992 skipped=1 failed=0   (was 966)
$ ./gradlew generateOpenApi && git diff spec/openapi.yaml
-          maxLength: 2147483647 / -          minLength: 6 / +          minLength: 1      (WebChangePasswordRequest.newPassword)
$ npx @redocly/cli@1.34.5 lint spec/openapi.yaml -> valid ; gen:api in ArchForgeAdmin and ArchForgeWeb -> 0 diff lines
$ java -jar archforge-server-{admin,web}.jar (dev) + /tmp/af_smoke3.py
change-password weak -> "密码至少 8 位，且包含大写字母、小写字母和数字" ; strong -> true
old access token on /web/user/profile -> 401 ; old refresh token -> "refresh token 无效或已过期" (password restored afterwards)
articles pageSize=100000 -> pageSize 100 ; categories -> [('产品', 1)] ; forgot-password unknown address -> true
admin (super admin): /admin/user, /admin/role, /admin/task -> code 0 ; /admin/file?pageSize=0 -> code 0, pageSize 1
chat: session created, admin restarted, GET /admin/chat/sessions -> 1 session ; deleted -> 0
web log: the weak password is one WARN line "business error: code=10607,…", no stack; start-up has no "Failed to cancel scheduled instance"
```
**Findings**:
- All twelve findings (9–20) are closed. Every behaviour change has a test that was seen failing first, except
  `ServerMonitorServiceTest` (it adds missing coverage for existing behaviour and passed on its first run).
- Removing the role gate needed `TaskController` to name permissions. `task:*` has no `sys_menu` row (V25 removed the
  example-task menus), so no role can be granted it: `/admin/task` stays super-admin only, as before. Seeding a task
  menu is a product decision and was not made here.
- The contract changed in one place (above): a relaxed request constraint, not a breaking change; `oasdiff` is not
  installed locally, CI runs it.
**Warnings**:
- Non-admin roles now get what their permissions say. Those grants were never effective before and nobody has
  reviewed them.
- `SaTokenDaoRebinder` exists for server-admin tests only; server-web tests have the same latent ordering trap.
- The images were not rebuilt; `TZ` was checked on the existing all-in-one image only.
- Chat sessions held in memory before this deployment are gone.
**Skipped**: prod-topology smoke, ArchForgeAdmin / ArchForgeWeb gates and browser e2e were not repeated; the Web
client's behaviour after `change-password` (the caller is logged out) was not looked at in a browser.
**Services**: server-admin :8080 and server-web :8081 started and stopped (admin twice); throwaway containers from
`archforge:allinone` ran with `--rm`. Dev Redis and PostgreSQL stay up. The e2e user's password is back to its
original value.

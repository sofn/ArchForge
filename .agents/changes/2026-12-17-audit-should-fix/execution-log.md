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

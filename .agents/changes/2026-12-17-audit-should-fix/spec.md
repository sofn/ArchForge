# Spec: fix the should-fix findings (9–20) of the 2026-12-16 audit

Date: 2026-12-16 · Status: done 2026-12-17 (approved 2026-12-16)

## Background & Goals

Findings 1–8 are fixed (`.agents/changes/2026-12-16-audit-must-fix/`). The owner asked to continue with the
should-fix findings 9–20 of `../codeplans/ArchForge/report/2026-12-16-code-audit.md`.

## Current State (verified in the audit; file:line in the report)

| # | Finding | Where |
|---|---------|-------|
| 9 | Changing or resetting a password leaves every token and refresh token valid; `change-password` asks for 6 characters while register / reset ask for 8 with mixed case and a digit | `WebAuthController.resetPassword`, `WebUserController.changePassword`, `AdminUserServiceImpl.resetPassword` |
| 10 | The username is the e-mail's local part; `john+test@…` or `a@…` break `USERNAME_PATTERN` → 500 after the code is spent | `WebAuthController.generateUsername` |
| 11 | The refresh token lives exactly as long as the access token; get-then-delete is not atomic | `WebRefreshTokenService` |
| 12 | 20 admin controllers carry `@SaCheckRole("ADMIN")`, which only `is_admin` accounts hold — roles, the permission matrix and data scope cannot grant anything | e.g. `MetaTableController.java:47`, `ArchForgeStpInterface.getRoleList` |
| 13 | An empty `allowed-job-beans` allows every bean; the run does not re-check | `SysScheduledJobServiceImpl.validateInput`, `ReflectionJobHandler.run` |
| 14 | `pageSize` has no upper bound (`/web/articles`, `/web/user/articles`, `/admin/file` — 0 is a 500); one query per article for category and cover, one count per category | `WebCmsController`, `FileController.listFiles` |
| 15 | ChatAI sessions and histories live in one JVM's memory without a bound; README says "streamed" | `ChatAiService` |
| 16 | `verification-code/send` and `forgot-password` say whether an e-mail is registered | `WebAuthController.java` |
| 17 | Times are taken in the system zone; no image sets `TZ`, so containers run 8 h off the developers' machines | `LocalDateTime.now(ZoneId.systemDefault())` throughout; Dockerfiles |
| 18 | Business and validation errors are logged at ERROR with a stack; every start logs a WARN stack per paused job | `ErrorExceptionHandle`, `DbSchedulerJobRuntime.cancelSchedule` |
| 19 | README / architecture.md / CLAUDE.md / standard.md / repos.yaml contradict the code; the Boot version is written 14 times | docs; 8 build files |
| 20 | No test for `ServerMonitorService` | — (the other gaps of finding 20 were closed with 1–8) |

## Scope

### In (one commit per finding, test first wherever behaviour changes)

- **9** After a password change, reset (web) or admin reset: log the user out everywhere (`StpWebUtil.logout(userId)` /
  `StpAdminUtil.logout(userId)`) and drop their refresh tokens (stored per user from now on). `change-password`
  uses the register rule.
- **10** The generated username keeps `[a-zA-Z0-9_.-]`, replaces the rest with `_`, and is padded to 2 characters.
- **11** Refresh tokens get their own lifetime, `arch-forge.token.refresh-timeout` (default 30 days); validation is
  one atomic `getAndDelete`.
- **12** Per the owner's choice (Open Questions).
- **13** An empty allow-list allows nothing; `ReflectionJobHandler` checks the list again before it runs a bean.
- **14** One helper clamps `pageSize` to 1–100 for the three endpoints; category names and covers are loaded in one
  query per page; the category list counts with one grouped query.
- **15** Per the owner's choice (Open Questions). README says what the code does.
- **16** `forgot-password` and the reset-purpose `send` always answer success and only mail registered addresses.
  Registration keeps its "already registered" answer (it is rate limited since finding 3).
- **17** Per the owner's choice (Open Questions).
- **18** Expected business / validation errors log at WARN without a stack (5xx stay ERROR with a stack); cancelling
  a schedule that does not exist is not an error.
- **19** The five documents say what the code does; the Boot version comes from one `gradle.properties` entry.
- **20** One test for `ServerMonitorService.getServerInfo()` (the five sections are present and non-empty).

### Out

- Findings 21–32, ArchForgeAdmin / ArchForgeWeb changes, ArchForgeDocs.
- Moving existing sessions or tokens: old refresh tokens simply stop working once (users log in again).

## Data & API Changes

- Contract: none expected (same paths and shapes). `forgot-password` no longer answers `EMAIL_NOT_REGISTERED`.
- DB: none.
- Config: `arch-forge.token.refresh-timeout`; `springBootVersion` in `gradle.properties`; `TZ` in the images or a
  zone property (finding 17).
- Docs: `docs/specs/security.md`, `AGENTS.md` Breaking Changes, README ×2, CLAUDE.md, architecture.md, standard.md,
  repos.yaml.

## Risks

- **9 / 11**: every user is logged out once when their stored refresh token no longer matches the new layout.
- **12 (if the gate is removed)**: accounts with a non-admin role gain exactly what their role's permissions say —
  after years of a blanket 403 nobody has reviewed those grants. A coverage test must prove every admin handler
  carries `@SaCheckPermission` before the gate goes.
- **13**: a deployment that relied on the empty list loses its jobs' ability to be edited until it lists the beans.
- **16**: the Web client shows "sent" for unknown addresses — intended.
- **18**: dashboards that count ERROR lines drop sharply.
- Rollback: one commit per finding.

## Open Questions

- [x] **12** → owner chose **A** (remove the gate). Options were — A: remove the class-level `@SaCheckRole("ADMIN")` so method permissions and data scope decide
  (with the coverage test first); B: leave the gate, only write it down as intended. → owner
- [x] **15** → owner chose **B** (bound it and store in Redis). Options were — A: bound it (20 sessions per user, 100 messages per session, oldest dropped) and stay in memory;
  B: move sessions to Redis as well (works across instances and restarts). → owner
- [x] **17** → owner chose **A** (`TZ` in the images). Options were — A: `ENV TZ=Asia/Shanghai` in the four Dockerfiles and the compose files; B: a configured
  `arch-forge.time-zone` used by the code instead of the system zone (larger: ~60 call sites). → owner
- [x] Push straight to `main` → owner: yes

## HARD-GATE Confirmations

- [x] Contract-sync rule checked (regenerate + diff in the last task)
- [x] No deleted-API resurrection
- [x] Verification matrix planned (`tasks.md` Verify column; full `./gradlew verify`, both jars booted)

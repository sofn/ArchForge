# Tasks: ArchForgeAdmin + backend-admin small fixes

Each behaviour task: failing test first where applicable, then the fix, then module/repo verification.

| # | Repo | Task | Files | Verify | Status |
|---|------|------|-------|--------|--------|
| T1 | `ArchForge` | A1 — Flyway V30 fixes Server Monitor menu path (`/system/monitor/server/index` → `/monitor/server/index`) | new `V30__fix_server_monitor_menu_path.sql`; assertion in `PermissionSeedConsistencyIntegrationTest` | `./gradlew :archforge-server-admin:test --tests '*PermissionSeedConsistencyIntegrationTest*'` | pending |
| T2 | `ArchForge` | A2 — filter blank/null permissions in `AdminLoginUserFactory.getRoleInfo` | `AdminLoginUserFactory.java`, `AdminLoginUserFactoryTest.java` | `./gradlew :archforge-server-admin:test --tests '*AdminLoginUserFactoryTest*'` | pending |
| T3 | `ArchForge` | A3 — clean `sys_role_menu` on role delete/soft-delete | `SysRoleServiceImpl.java`, new/updated `SysRoleServiceTest` | `./gradlew :archforge-builtin:archforge-admin-user:test :archforge-server-admin:test --tests '*Role*'` | pending |
| T4 | `ArchForge` | Backend full gate & push | `execution-log.md` | `./gradlew verify` | pending |
| T5 | `ArchForgeAdmin` | A7 — ignore generated SDK files in `.prettierignore`, sync `schema.d.ts` / `enums.generated.ts`, fix `linter.yml` install ordering | `.prettierignore`, `src/types/schema.d.ts`, `src/types/enums.generated.ts`, `.github/workflows/linter.yml` | `pnpm gen:api && git diff --exit-code src/types/schema.d.ts && pnpm lint && pnpm typecheck` | pending |
| T6 | `ArchForgeAdmin` | A4 — call `POST /admin/auth/logout` on user logout (best-effort with `refreshToken`), skip on forced expiry logout | `src/api/user.ts`, `src/store/modules/user.ts`, `src/utils/http/index.ts`, new `src/store/modules/user.test.ts` | `pnpm test` | pending |
| T7 | `ArchForgeAdmin` | A5 — guard Dashboard API calls by `dashboard:view` and User page `getAllRoleList` by `system:role:query` | `src/views/welcome/index.vue`, `src/views/system/user/utils/hook.tsx`, unit tests | `pnpm test && pnpm typecheck` | pending |
| T8 | `ArchForgeAdmin` | A6 — hide template demo menus (and static `chatai` route) per Open Question | `src/router/index.ts` (and `src/router/modules/chatai.ts` / test) | `pnpm test && pnpm lint && pnpm typecheck && pnpm build` | pending |
| T9 | Both | Live browser verification (Playwright against `server-admin :8080` + `ArchForgeAdmin :8848`), push & CI check | `execution-log.md` | Login → Server Monitor renders (not blank) → no demo menus → logout revokes server token (old token 401) → non-admin role without `dashboard:view` has 0 403 toasts & no blank permission | pending |

Status values: `pending` / `in_progress` / `done` / `blocked(<reason>)`

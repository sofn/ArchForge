# Spec: fix known ArchForgeAdmin + backend-admin small bugs from browser verification

Date: 2026-12-20 · Status: done 2026-12-20 (approved 2026-12-20)

## Background & Goals

Browser verification after the 2026-12-16/17 audit fixes surfaced 7 small cross-repo defects across `ArchForge` (backend `server-admin` / `admin-user`) and `ArchForgeAdmin` (Vue 3 admin console), tracked in `../codeplans/ArchForge/report/2026-12-16-code-audit.md` and `2026-12-17-session-handoff.md`. This change fixes all 7 cleanly and verifies them with unit/integration tests plus real browser checks.

## Current State (verified in code; every claim cites file + Class.method / symbol)

| # | Defect | Repo | Where |
|---|--------|------|-------|
| A1 | Server Monitor menu renders blank page: `V3__init_menu_data.sql:29` seeds `menu_id=15` (`ServerInfo`) with `/system/monitor/server/index`, which `V4__fix_menu_paths.sql` forgot to update (while `data-admin-user.sql:19` has `/monitor/server/index` and the Vue page lives at `ArchForgeAdmin/src/views/monitor/server/index.vue`) | `ArchForge` | `archforge-common-jpa/.../db/migration/__root/V3__init_menu_data.sql:29`, `V4__fix_menu_paths.sql` |
| A2 | Login response `permissions` list includes an empty string `""` for non-admin roles: `AdminLoginUserFactory.getRoleInfo` collects `SysMenu::getPermission` without filtering null/blank strings (directory menus have `permission = ''`) | `ArchForge` | `archforge-server-admin/.../service/login/AdminLoginUserFactory.java:102` (`AdminLoginUserFactory.getRoleInfo`) |
| A3 | Deleting a role leaves orphaned rows in `sys_role_menu`: `SysRoleServiceImpl.deleteById` and `softDeleteById` never call `SysRoleMenuRepository.deleteByRoleId(id)` (unlike `SysMenuServiceImpl.deleteById`, which cleans `deleteByMenuId`) | `ArchForge` | `archforge-builtin/archforge-admin-user/.../internal/service/SysRoleServiceImpl.java:71,77` (`deleteById`, `softDeleteById`) |
| A4 | Admin logout only clears local cookies/storage and never calls `POST /admin/auth/logout`, leaving the server-side sa-token session and refresh token valid for up to 7 days | `ArchForgeAdmin` | `src/store/modules/user.ts:96` (`useUserStore.logOut`), `src/api/user.ts` |
| A5 | Roles without `dashboard:view` hit 403 error toasts on `/welcome` (fires 4 dashboard API calls unconditionally); roles on User Management without `system:role:query` hit 403 on `/admin/role/all` | `ArchForgeAdmin` | `src/views/welcome/index.vue:68` (`onMounted`), `src/views/system/user/utils/hook.tsx:520` (`onMounted`) |
| A6 | Template demo menus (`able`, `about`, `board`, `components`, `editor`, `error`, `form`, `formdesign`, `guide`, `list`, `markdown`, `mind`, `nested`, `ppt`, `result`, `table`) and static `chatai` route show up in the sidebar for every logged-in account | `ArchForgeAdmin` | `src/router/index.ts:45` (`import.meta.glob`), `src/router/modules/*.ts` |
| A7 | CI `SDK sync check` in `.github/workflows/linter.yml` fails or drifts on formatting: `pnpm gen:api` outputs raw `openapi-typescript` formatting while `pnpm lint:prettier` reformats `src/types/schema.d.ts`, and `linter.yml` runs `pnpm gen:api` + `pnpm test` before `pnpm install` | `ArchForgeAdmin` | `package.json:15,20`, `.github/workflows/linter.yml:58-76` |

## Scope

### In

1. **A1 (Backend Flyway V30)**:
   - Add `V30__fix_server_monitor_menu_path.sql` in `archforge-common/archforge-common-jpa/src/main/resources/db/migration/__root/` updating `sys_menu` `path` from `/system/monitor/server/index` to `/monitor/server/index` (where `menu_id = 15` and `path = '/system/monitor/server/index'`).
   - Add an assertion in existing Flyway/permission seed integration tests verifying `ServerInfo` resolves to `/monitor/server/index`.
2. **A2 (Backend `AdminLoginUserFactory`)**:
   - Filter out null/blank permissions when building `RoleInfo.permissions` in `AdminLoginUserFactory.getRoleInfo` (`.filter(StringUtils::isNotBlank)`).
   - Add unit test in `AdminLoginUserFactoryTest` asserting blank/null menu permissions are excluded.
3. **A3 (Backend `SysRoleServiceImpl`)**:
   - Inject `SysRoleMenuRepository` into `SysRoleServiceImpl` and call `roleMenuRepository.deleteByRoleId(id)` in both `deleteById` and `softDeleteById` (matching `SysMenuServiceImpl`).
   - Add unit/integration test asserting deleting a role removes its `sys_role_menu` rows.
4. **A4 (`ArchForgeAdmin` Logout calls backend)**:
   - Add `logoutApi(data?: { refreshToken?: string })` in `src/api/user.ts` calling `POST /admin/auth/logout`.
   - In `useUserStore.logOut()` (and separate `clearSession()` helper or optional `{ skipServer?: boolean }` flag for forced 401/refresh-failure logout so expired tokens don't loop): read `getToken()?.refreshToken`, fire `POST /admin/auth/logout` best-effort (swallowing network/401 errors without triggering refresh or error toast), then clear local state/token/router and navigate to `/login`.
   - Add unit test verifying manual logout calls `POST /admin/auth/logout` with `refreshToken` and clears local state even if the API rejects, while forced session-expiry logout skips the server call.
5. **A5 (`ArchForgeAdmin` Permission-guarded Dashboard & Role dropdown)**:
   - In `src/views/welcome/index.vue`: check `hasPerms("dashboard:view")` before calling the 4 dashboard endpoints; when lacking permission, render a clean welcome/no-dashboard-data card instead of firing 403 requests.
   - In `src/views/system/user/utils/hook.tsx`: guard `getAllRoleList()` behind `hasPerms("system:role:query")` (or `hasPerms("system:user:edit")`, specifically `system:role:query` which `/admin/role/all` requires) so users with only `system:user:list` don't get a 403 toast on mount.
6. **A6 (`ArchForgeAdmin` Hide template demo menus)**:
   - Per owner's choice in Open Questions (default **A**: gate demo static routes behind `import.meta.env.DEV && import.meta.env.VITE_SHOW_DEMO_MENUS === "true"` or remove them from `src/router/index.ts` static glob so only real product routes `home.ts`, `cms.ts` (already `showLink: false`), `remaining.ts`, plus backend dynamic menus appear in the sidebar; also hide static `chatai.ts` since `V17` already delivers `ChatAi` dynamically via `chatai:use` permission).
7. **A7 (`ArchForgeAdmin` CI SDK sync & prettier alignment)**:
   - Update `package.json` `gen:api` script to run `prettier --write src/types/schema.d.ts` right after `openapi-typescript` (or add `src/types/schema.d.ts` and `src/types/enums.generated.ts` to `.prettierignore` so raw generator output matches `pnpm lint:prettier`), regenerate `src/types/schema.d.ts` + `src/types/enums.generated.ts`, and fix `.github/workflows/linter.yml` step ordering so `pnpm install --frozen-lockfile` runs **before** `SDK sync check`, `Test`, and `Lint`.

### Out

- Deleting the demo view files under `src/views/able`, `src/views/components`, etc. (keeping the diff surgical unless requested).
- Adding `/admin/task` menu seed row (separate product decision).
- Rebuilding Docker images.

## Data & API Changes

- **DB (`ArchForge`)**: new Flyway migration `V30__fix_server_monitor_menu_path.sql` (idempotent single-row UPDATE on `sys_menu`).
- **API**: none (all endpoints already exist in `spec/openapi.yaml`).
- **Frontend (`ArchForgeAdmin`)**: `src/types/schema.d.ts` synchronized with latest `ArchForge/spec/openapi.yaml`.

## Risks

- **A4**: Calling `/admin/auth/logout` inside `doRefreshToken()` catch handler would fail with 401 and could toast an error — mitigated by distinguishing user-initiated logout (`logOut()`) from local session reset (`resetLocalSession()` / `logOut({ remote: false })`) and marking logout requests silent/best-effort.
- **A6**: Hiding static `chatai.ts` relies on backend `V17` menu row (`menu_id = 123`, `path = '/chatai/index'`, `permission = 'chatai:use'`) being returned by `/admin/auth/get-async-routes` — will verify in live browser check with both admin and non-admin accounts.
- **A7**: Adding generated files to `.prettierignore` vs formatting inside `gen:api` — adding `src/types/schema.d.ts` and `src/types/enums.generated.ts` to `.prettierignore` is cleaner (matches `ArchForgeWeb` where `src/types/**` is ignored by lint/prettier) and avoids prettier-version drift in CI.

## Open Questions

- [x] **A6 (Template demo menus)** → owner chose **A** (hide all template demo menus and static `chatai` by default in `src/router/index.ts`, opt-in locally via `VITE_SHOW_DEMO_MENUS=true`).
- [x] **Approval & push** → owner approved implementing, verifying (including live Playwright browser check), and pushing both repos to `main`.

## HARD-GATE Confirmations

- [x] Contract-sync rule checked (`ArchForge`: `./gradlew generateOpenApi`; `ArchForgeAdmin`: `pnpm gen:api` + `gen-enums.mjs` + `git diff --exit-code`)
- [x] No deleted-API resurrection
- [x] Verification matrix planned (`tasks.md` Verify column: `./gradlew verify` on `ArchForge`; `pnpm test`, `pnpm lint`, `pnpm typecheck`, `pnpm build`, and live Playwright browser checks against `server-admin` + `ArchForgeAdmin`)

# Execution Log: ArchForgeAdmin + backend-admin small fixes

## 2026-12-20 — T1–T9 complete

### Commits

**`ArchForge` (`main`)**:
- `efed4790` — `docs(changes): plan ArchForgeAdmin and backend-admin small fixes`
- `276f7d34` — `fix(menu): Flyway V30 fixes server monitor menu path to /monitor/server/index`
- `51ded39d` — `fix(auth): filter blank menu permissions out of role permission set on login`
- `a523e2a3` — `fix(role): delete sys_role_menu associations when deleting a role`
- (close-out commit) — `docs(changes): execution log for ArchForgeAdmin and backend-admin small fixes`

**`ArchForgeAdmin` (`main`)**:
- `35a1ab6` — `chore(ci): keep generated SDK types untouched by prettier and install deps before SDK check`
- `56c7b79` — `fix(auth): revoke server session and refresh token on admin logout`
- `f83bd5f` — `fix(auth): guard dashboard and user-page role queries behind view/query permissions`
- `dc648d5` — `fix(router): hide template demo menus and static chatai by default`

### Automated Gate Verification

- **`ArchForge`**:
  - Targeted tests: `./gradlew spotlessApply :archforge-builtin:archforge-admin-user:test --tests '*SysRoleServiceImplTest*' :archforge-server-admin:test --tests '*AdminLoginUserFactoryTest*' --tests '*PermissionSeedConsistencyIntegrationTest*'` → `BUILD SUCCESSFUL in 52s`.
  - Full gate: `./gradlew verify` → `Result: PASS`, `BUILD SUCCESSFUL in 4m 35s`.
- **`ArchForgeAdmin`**:
  - SDK sync: `pnpm gen:api && git diff --exit-code src/types/schema.d.ts` → exit 0 (zero diff).
  - Tests: `pnpm test` → `Test Files 12 passed (12)`, `Tests 40 passed (40)` (added `user.test.ts`, `welcome/index.test.ts`, `staticModules.test.ts`).
  - Lint & Typecheck: `pnpm lint` (ESLint `--max-warnings 0` + Prettier + Stylelint) & `pnpm typecheck` (`vue-tsc --noEmit`) → exit 0.
  - Production build: `pnpm build` → `built in 24.90s` (`dist` 21.25 MB).

### Live Playwright Browser Verification (`server-admin :8080` + `ArchForgeAdmin :8848`)

1. **Super-admin flow**:
   - Logged in as `admin`, confirmed sidebar hides all 16 template demo menus (`组件`, `纯粹表格`, `思维导图`, `PPT`, `表单设计`, `引导页`, etc.).
   - Navigated to `/#/monitor/server/index` (migrated by Flyway V30): rendered full CPU / Memory / JVM info (`Intel Xeon Processor`, `15.62 GB`) — no longer blank.
   - Clicked UI logout: intercepted `POST /api/admin/auth/logout` → `200`, redirected to `/#/login`, and replaying the previous Bearer token against `/api/admin/auth/getLoginUserInfo` returned **`401`**.
   - Zero console errors, zero unexpected HTTP ≥400 responses.
2. **Non-admin role flow** (temp role with directory menu `1` + user list menu `5` only; no `dashboard:view`, no `system:role:query`):
   - Login response permissions: `["system:user:list"]` — zero empty/blank strings.
   - `/#/welcome` rendered fallback card (`欢迎使用 ArchForge 管理后台（当前角色未开通仪表盘统计权限）`) without firing 403 dashboard requests.
   - `/#/system/user/index` loaded with **0 HTTP ≥400 errors** (no `/admin/role/all` 403 toast).
   - Deleted temp user and temp role, then queried `/admin/role/menu-ids` for that role → `data: []` (`sys_role_menu` rows cleaned).
3. All temporary dev servers stopped and ports `8080` / `8848` freed.

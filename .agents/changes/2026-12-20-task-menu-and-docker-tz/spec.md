# Spec: seed task:* menu/buttons in archforge-module-task and align ArchForgeAdmin task view

Date: 2026-12-20 · Status: done 2026-12-20 (approved 2026-12-20)

## Background & Goals

`archforge-module-task` is assembled into `archforge-server-admin` by default and guards `/admin/task/**` with `task:list`, `task:add`, `task:edit`, `task:remove`, `task:start`, `task:complete`, and `task:cancel`. However:
- `V25__remove_example_task_menu.sql` deleted the legacy `V8` menu rows (`example:task:*`), leaving no `sys_menu` rows for `task:*`.
- `PermissionSeedConsistencyIntegrationTest` only scanned `com.lesofn.archforge.server.admin`, missing controllers inside L4 modules such as `com.lesofn.archforge.task.internal.web.TaskController`.
- `ArchForgeAdmin/src/views/example/task/index.vue` still checked legacy `example:task:*` permissions on its 6 action buttons.

Additionally, Docker `fulljre` and `jlink` images were rebuilt against Spring Boot 4.2.0 and verified for `TZ=Asia/Shanghai` (both OS `date` and JVM `ZoneId.systemDefault()`).

## Scope

1. Extend `PermissionSeedConsistencyIntegrationTest` to scan `"com.lesofn.archforge"` (covering all assembled business modules).
2. Add idempotent `archforge-module-task/src/main/resources/db/migration/task/V2__task_menu.sql` seeding the `任务管理` menu (`path = '/example/task/index'`, `permission = 'task:list'`) and 6 button rows (`task:add`, `task:edit`, `task:remove`, `task:start`, `task:complete`, `task:cancel`), granting them to role `1` (`admin`).
3. Update `ArchForgeAdmin/src/views/example/task/index.vue` button permission checks from `example:task:*` to `task:*`.
4. Verify via `./gradlew verify` (`ArchForge`), `pnpm test && pnpm lint && pnpm typecheck && pnpm build` (`ArchForgeAdmin`), and push both repos + update `codeplans` handoff/audit report.

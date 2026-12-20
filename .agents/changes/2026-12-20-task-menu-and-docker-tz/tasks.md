# Tasks: task:* menu seed & frontend alignment

| # | Repo | Task | Files | Verify | Status |
|---|------|------|-------|--------|--------|
| T1 | `ArchForge` | Expand `PermissionSeedConsistencyIntegrationTest` to scan `com.lesofn.archforge` (RED) and add `archforge-module-task/.../db/migration/task/V2__task_menu.sql` (GREEN) | `PermissionSeedConsistencyIntegrationTest.java`, `V2__task_menu.sql` | `./gradlew :archforge-server-admin:test --tests '*PermissionSeedConsistencyIntegrationTest*'` | done |
| T2 | `ArchForgeAdmin` | Align `src/views/example/task/index.vue` button permissions from `example:task:*` to `task:*` | `src/views/example/task/index.vue` | `pnpm test && pnpm lint && pnpm typecheck && pnpm build` | done |
| T3 | Both + `codeplans` | Run full `./gradlew verify`, write `execution-log.md`, update `codeplans` audit report & handoff (incl. Docker TZ & ArchForgeDocs sync), push | `execution-log.md`, `codeplans/...` | `./gradlew verify` | done |

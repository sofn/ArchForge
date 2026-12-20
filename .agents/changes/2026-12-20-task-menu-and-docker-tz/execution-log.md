# Execution Log: task:* menu seed, frontend alignment, and Docker TZ verification

## 2026-12-20 — T1–T3 complete

### Docker Image Rebuild & `TZ=Asia/Shanghai` Verification

- `docker/fulljre/Dockerfile` (`azul/zulu-openjdk-alpine:25-jre`, Spring Boot 4.2.0 jar): built cleanly; `date` → `Sun Dec 20 11:31:32 CST 2026`; JVM `ZoneId.systemDefault()` → `Asia/Shanghai` (`2026-12-20T11:34:49`).
- `docker/jlink/Dockerfile` (`azul/zulu-openjdk:25` training + Project Leyden `app.aot` 98.5 MB + `jlink` minimal JRE on `debian:trixie-slim`): built cleanly; `/usr/share/zoneinfo/Asia/Shanghai` present; `date` → `Sun Dec 20 11:34:05 CST 2026`; JVM `ZoneId.systemDefault()` → `Asia/Shanghai` (`2026-12-20T11:35:14`).
- Temporary verification images removed; `archforge-allinone-*` untouched.

### TDD & Verification Evidence

- **T1 (`ArchForge`)**:
  - RED: Expanded `PermissionSeedConsistencyIntegrationTest` scan package from `com.lesofn.archforge.server.admin` to `com.lesofn.archforge` → failed as expected on the 7 unseeded `task:*` permissions in `TaskController`.
  - GREEN: Added idempotent `archforge-module-task/src/main/resources/db/migration/task/V2__task_menu.sql` seeding `任务管理` (`/example/task/index`, `task:list`) and 6 action buttons (`task:add/edit/remove/start/complete/cancel`) granted to role `1`; `./gradlew :archforge-server-admin:test --tests '*PermissionSeedConsistencyIntegrationTest*'` → `BUILD SUCCESSFUL in 51s`.
- **T2 (`ArchForgeAdmin`)**:
  - Aligned `src/views/example/task/index.vue` button permissions from `example:task:*` to `task:*`.
  - `pnpm test` (12 files / 40 tests) + `pnpm lint` + `pnpm typecheck` + `pnpm build` → exit 0.
- **T3 (Full gate)**:
  - `./gradlew verify` → `Result: PASS`, `BUILD SUCCESSFUL in 2m 50s`.

# Spec: Spring Boot 4.2 upgrade, dependency refresh, full verification, code audit

Date: 2026-12-16 · Status: done 2026-12-16 (approved the same day)

## Background & Goals

Owner request (2026-12-16):

1. Upgrade Spring Boot to the latest release; upgrade the other dependencies with it.
2. Run the complete test set afterwards — automated tests and end-to-end.
3. Scan the whole project for problems (structure, security, function, architecture) and save the report to
   `../codeplans/ArchForge/report/`.
4. Push when done.

## Current State (verified 2026-12-16)

- Spring Boot is **4.1.0**, hard-coded in 14 places:
  `build.gradle.kts:377`, `archforge-server-admin/build.gradle.kts:4,155,196`,
  `archforge-server-web/build.gradle.kts:2,93,120`, `archforge-common/archforge-common-jpa/build.gradle.kts:10`,
  `archforge-builtin/archforge-meta-runtime/build.gradle.kts:7`,
  `archforge-builtin/archforge-admin-user/build.gradle.kts:7`, `archforge-module-cms/build.gradle.kts:7`,
  `archforge-cli/src/main/resources/templates/new/build.gradle.kts:3,29,37`.
- Latest Spring Boot on Maven Central is **4.2.0** (published 2026-11-19). Its BOM moves Spring Framework
  7.0.8 → 7.1.0, Hibernate 7.4.1 → 7.4.15, Flyway 12.4.0 → 12.11.0, Micrometer 1.17 → 1.18, Micrometer Tracing
  1.7 → 1.8, OpenTelemetry 1.62 → 1.68, JUnit 6.0.3 → 6.1.3, Groovy 5.0.6 → 5.1.3, Jackson 3.1.4 → 3.1.8,
  Lettuce 7.5 → 7.8, Spring Data 2026.0 → 2026.1.
- Third-party versions are pinned in `archforge-dependencies/build.gradle.kts:34-129`; several pins duplicate
  artifacts the Boot BOM manages (postgresql, lombok, slf4j, junit, groovy, hibernate-processor, micrometer,
  opentelemetry, flyway, freemarker, commons-lang3, commons-codec, jspecify).
- Tool versions live in `build.gradle.kts:6-27,191` (plugins, Error Prone 2.50.0, Checkstyle 10.26.1, SpotBugs
  4.10.4, JaCoCo 0.8.15, NullAway 0.14.1); `settings.gradle.kts:11` (GraalVM native 0.11.5);
  `archforge-cli/build.gradle.kts:2` (shadow 8.3.5); `archforge-server-admin/build.gradle.kts:8,16` (Flyway
  plugin 12.4.0); `gradle/wrapper/gradle-wrapper.properties:3` and the CLI template wrapper (Gradle 9.5.1).
- Formatting is Spotless + **Eclipse JDT** (`build.gradle.kts:165-170`), not google-java-format.
- sa-token uses the `sa-token-spring-boot3-starter` artifact on Boot 4 (`archforge-infrastructure/build.gradle.kts:46`).
  A `sa-token-spring-boot4-starter` exists upstream (1.45.0, 1.46.0).
- All four repositories are clean and level with `origin/main`. No open change directory.
- Environment: JDK 25.0.3, Docker available, `docker-postgres-1` (dev DB, :5432) is up, `docker-redis-1` is
  **exited**, ports 8080/8081/3000/8848 are free. `node_modules`, Gradle and Playwright caches were deleted in the
  disk cleanup — the first run re-downloads them. `gh` is authenticated. `native-image`, `oasdiff`, `psql`,
  `redis-cli` are not installed; `OWASP_NVD_API_KEY` is not set.
- End-to-end tests exist only in ArchForgeWeb (`apps/web/e2e/*.spec.ts`, 4 Playwright specs; `auth.spec.ts` skips
  itself without `E2E_USERNAME`/`E2E_PASSWORD`). ArchForgeAdmin has unit tests only (vitest).

## Scope

### In

- Spring Boot 4.1.0 → 4.2.0 everywhere it is named, including the `archforge new` template.
- Version policy for everything else:
  - **Boot-managed artifacts** follow the Boot 4.2.0 BOM (never ahead of it).
  - **Everything else** moves to the newest stable release published on or before 2026-12-09 (7-day rule from
    the owner's dependency policy; no alpha/beta/RC/milestone).
  - **Majors** (Redisson 4, db-scheduler 17, OSHI 7, Checkstyle 14, Spotless 8, Shadow 9) each get their own
    commit. A major is **held back** — and listed with its reason — when it needs a DB migration, changes the
    public contract, or needs more than a localized adaptation. Gates are never weakened to make one pass.
  - Target table: `tasks.md` (T2–T9).
- Code changes the upgrade forces (compile errors, removed/deprecated APIs, new static-analysis findings) — fixed
  at the root, nothing suppressed.
- Version strings in `README.md`, `README.zh-CN.md`, `CLAUDE.md`,
  `.agents/skills/archforge-project-standard/standard.md`.
- Full verification matrix (`test-spec.md`): every Gradle gate, CI-equivalent contract and scaffold gates,
  startup smoke in dev and prod topology, Admin and Web client gates, Web Playwright e2e, Admin browser smoke.
- Whole-repository audit of ArchForge (backend) → Chinese report
  `../codeplans/ArchForge/report/2026-12-16-code-audit.md`. Report only; findings are not fixed in this change.
- Push ArchForge and `codeplans`.

### Out

- Fixing audit findings (separate changes, after the owner picks which).
- ArchForgeDocs version strings ("Spring Boot 4.1", "Gradle 9.5.1" on ~14 lines, EN + ZH) — follow-up.
- GraalVM native plugin 0.11.5 → 1.1.21: no `native-image` toolchain here, so the result cannot be verified.
- springdoc 3.2.1 (amended during T11): it is the first release on swagger-core 3.0.0, which drags Jackson 3 to
  3.2.3 — ahead of the Boot 4.2.0 BOM (3.1.8) on every request path. springdoc stops at **3.2.0** (swagger-core
  2.2.55); the applications boot with it on 4.2.0 and the generated contract is byte-identical.
- OWASP dependency-check plugin (13.1.0 is 3 days old), springdoc 3.3.0, Redisson 4.9.0, OSHI 7.9.0,
  Error Prone 2.54.0, Gradle 9.9.4, AWS SDK > 2.60.3 — all younger than 7 days.
- Flyway 13, Hibernate 8, Groovy 6, JUnit 6.2 — ahead of the Boot 4.2.0 BOM.
- Switching to `sa-token-spring-boot4-starter` — only if the boot3 starter breaks on 4.2; otherwise an audit note.
- Centralizing the Boot version into one property — not asked; goes into the audit report.

## Business Rules

- No behaviour change is intended. Any observable change the upgrade causes (response shape, error code, header,
  log format) is a regression until proven otherwise and is recorded in `execution-log.md`.
- Anti-bypass rules of `AGENTS.md` apply unchanged: no skipped tests, no lowered floors, no new suppressions.

## Data & API Changes

- Contract: `spec/openapi.yaml` is regenerated (`./gradlew generateOpenApi`). springdoc 3.0.3 → 3.2.1 may change
  the generated text. A diff is committed in the same change only if `oasdiff breaking` against `origin/main`
  reports nothing; a breaking diff stops the springdoc bump.
- DB: no Flyway migration. Flyway stays on 12.x. If db-scheduler 17 needs a schema change it is held back.
- Config: no new `arch-forge.*` keys. Renamed/removed Spring properties surfaced by 4.2 are migrated in place.

## Risks

- **Dev database**: the smoke and e2e runs boot the upgraded jars against `docker-postgres-1` (the existing dev
  DB). Flyway only validates (no new migrations); e2e creates one web user and reads seeded articles. Nothing is
  dropped or truncated.
- **Services started**: `docker compose -f docker/docker-compose.infra.yml up -d redis` (restarts the exited dev
  Redis), server-admin :8080, server-web :8081, Vite :8848, Next :3000 — all stopped by explicit PID afterwards.
  The `archforge-allinone-*` containers are not touched.
- **Cross-repo**: ArchForgeAdmin / ArchForgeWeb are install-and-run only. They are modified **only if** the
  contract snapshot changes — then `pnpm gen:api` output (`src/types/schema.d.ts`) is committed and pushed there
  too, because their CI checks the types against ArchForge `main`.
- **Spotless 8** may reformat files with a newer Eclipse JDT; a reformat larger than incidental holds it back.
- **Rollback**: every step is its own commit; reverting a commit reverts one upgrade.
- Release notes for 4.2 could not be fetched (wiki 404), so breaking changes are found by compiling, the full
  gate chain and both boots — not by reading.

## Open Questions

- [x] Major upgrades → owner: attempt all six (hold back per the rule above)
- [x] Push target → owner: straight to `main`

## HARD-GATE Confirmations

- [x] Contract-sync rule checked (regenerate + diff + oasdiff planned as T11)
- [x] No deleted-API resurrection (`/system/menu`, `/system/role` untouched — no endpoint work)
- [x] Verification matrix planned (`test-spec.md`)

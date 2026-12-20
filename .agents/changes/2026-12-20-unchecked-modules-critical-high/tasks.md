# Tasks: unchecked-modules audit Critical (C1–C3) & High (H1–H11) fixes

Each behaviour task: failing test first, then the fix, then module verification. One commit per task.

| # | Finding | Files | Verify | Status |
|---|---------|-------|--------|--------|
| T1 | C1 — Decimal default 32-bit overflow OOM DoS | `MetaTableValidator.java`, `ColumnTypeResolver.java`, unit tests (`"1e2147483647"`, `"[1e2147483647]"`) | `./gradlew :archforge-builtin:archforge-meta-runtime:test :archforge-builtin:archforge-meta-designer:test` | pending |
| T2 | C2 — `MetaTableCodeGenerator` root deletion & symlink escape | `MetaTableCodeGenerator.java`, unit tests (projectRoot refused, symlink escape refused, extension `../` refused, `overwrite=false` protects `api`/`router`) | `./gradlew :archforge-builtin:archforge-meta-designer:test` | pending |
| T3 | C3 — Codegen template injection (Java/SQL/TS/Vue) & `basePath` validation | `CodeGenModelFactory.java`, `DefaultCodeGenTypeHandler.java`, `templates/codegen/*.ftl`, codegen escaping tests | `./gradlew :archforge-builtin:archforge-meta-designer:test` | pending |
| T4 | H1 — `menu.sql.ftl` `role_id=1`, V18 `menu_type=1`, safe permission match | `menu.sql.ftl`, codegen test asserting `role_id=1` and `menu_type=1` | `./gradlew :archforge-builtin:archforge-meta-designer:test` | pending |
| T5 | H2 — `MetaTableAdminServiceImpl.update()` non-DDL edits, drop+re-add flush, audit fields | `MetaTableAdminServiceImpl.java`, integration/unit tests | `./gradlew :archforge-server-admin:test --tests '*MetaTable*'` | pending |
| T6 | H3 — `MetaTableImportServiceImpl` `arrayElementType`, `NOT NULL DEFAULT`, `table_code` collision | `TableImportPreview.java`, `MetaTableImportServiceImpl.java`, `MetaTableAdminServiceImpl.java`, import tests | `./gradlew :archforge-server-admin:test --tests '*MetaTableImport*'` | pending |
| T7 | H4 — `RedisUtil.setCacheList` varargs bug | `RedisUtil.java`, new `RedisUtilTest.java` | `./gradlew :archforge-infrastructure:test --tests '*RedisUtilTest*'` | pending |
| T8 | H5 & H6 — `JsonUtil` Jackson 3 fixes + non-numeric & `@Sensitive` mapper split | `JsonUtil.java`, `JacksonConfig.java`, `JsonUtilTest.java`, `@Sensitive` tests | `./gradlew :archforge-common:archforge-common-base:test :archforge-infrastructure:test :archforge-server-admin:test --tests '*Sensitive*'` | pending |
| T9 | H7 & H8 — `MetaTableValidator` array parse crash & exact integer coercion | `MetaTableValidator.java`, `ColumnTypeResolver.java`, validator tests | `./gradlew :archforge-builtin:archforge-meta-runtime:test :archforge-builtin:archforge-meta-designer:test` | pending |
| T10 | H9 & H10 — `archforge-cli` `syncDbPassword` stdin/no-argv + `0600` `.env`/backups | `ComposeSupport.java`, `ProcessRunner.java`, `SecretGenerator.java`, `DbPasswordResolver.java`, `DbCommand.java`, CLI tests | `./gradlew :archforge-cli:test` | pending |
| T11 | H11 — `MetaCommand` arg injection & `NewCommand`/`ModuleCommand` `--group`/`--package` validation | `MetaCommand.java`, `NewCommand.java`, `ModuleCommand.java`, CLI tests | `./gradlew :archforge-cli:test` | pending |
| T12 | Full gates, contract sync, close-out | `execution-log.md`, `codeplans/ArchForge/report/2026-12-20-unchecked-modules-audit.md` | `./gradlew verify`; `./gradlew generateOpenApi` + diff | pending |

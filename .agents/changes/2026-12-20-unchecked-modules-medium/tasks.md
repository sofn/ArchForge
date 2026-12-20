# Tasks: unchecked-modules audit Medium (M1–M17) fixes

Each behaviour task: failing test first, then the fix, then module verification. One commit per task.

| # | Scope | Files | Verify | Status |
|---|-------|-------|--------|--------|
| T1 | M1 — `McpServerMode` JSON-RPC 2.0 parsing, notifications, id echo, `inputSchema` | `McpServerMode.java`, new `McpServerModeTest.java` | `./gradlew :archforge-cli:test --tests '*Mcp*'` | pending |
| T2 | M2–M5 — `DevStack` env precedence + PID startInstant check + duplicate guard; `SecretGenerator` quote-aware `.env` & RSA keypair consistency | `DevStack.java`, `SecretGenerator.java`, CLI tests | `./gradlew :archforge-cli:test` | pending |
| T3 | M7–M11 — `LogsCommand --stack`, `YamlConfigPatcher` server-web, `TemplateWriter` `NOFOLLOW_LINKS`, scaffold subproject toolchain/in-repo module deps, `DoctorCommand` Java check | `LogsCommand.java`, `ComposeSupport.java`, `YamlConfigPatcher.java`, `TemplateWriter.java`, `ModuleCommand.java`, `DoctorCommand.java`, `templates/new/build.gradle.kts`, CLI tests | `./gradlew :archforge-cli:test` | pending |
| T4 | M12 — `SchemaDiffEngine` composite unique & DDL ordering & no-op type diff; `ColumnTypeResolver` boolean `"1"` & typed empty array; `FULLTEXT` `'simple'` | `SchemaDiffEngine.java`, `ColumnTypeResolver.java`, `MetaTableDdlGenerator.java`, `AlterTableDdlGenerator.java`, tests | `./gradlew :archforge-builtin:archforge-meta-designer:test` | pending |
| T5 | M13 & M14 — LIKE `'!'` escaping, JSON/GEO search type, `@Column(name,nullable)`, codegen templates (`service`, `controller`, `update-request`, `migration.sql`, `integration-test`, `form-index.vue`) | `MetaTableAdminServiceImpl.java`, `DefaultCodeGenTypeHandler.java`, `templates/codegen/*.ftl`, tests | `./gradlew :archforge-builtin:archforge-meta-designer:test` | pending |
| T6 | M15 — `MetaTableValidator` GEO bounds, REFERENCE BIGINT/deleted=0/fail-closed, whitespace/empty-collection required, ENUM/DECIMAL/VARCHAR bounds, `convertValue` error wrapping | `MetaTableValidator.java`, `MetaTableValidatorTest.java` | `./gradlew :archforge-builtin:archforge-meta-runtime:test :archforge-server-admin:test --tests '*MetaTable*'` | pending |
| T7 | M16 — `RedisUtil.expire` safe unboxing, `keys` blank/cap/null guard, atomic `setCacheSet` | `RedisUtil.java`, `RedisUtilTest.java` | `./gradlew :archforge-infrastructure:test --tests '*RedisUtilTest*'` | pending |
| T8 | M17 — `JsonUtil` `from(URL)` try-with-resources + timeouts, `toFile` close & valid array JSON, `update` `valueToTree` & `ObjectNode` guard | `JsonUtil.java`, `JsonUtilRegressionTest.java` | `./gradlew :archforge-common:archforge-common-base:test` | pending |
| T9 | Full gates, contract sync, close-out | `execution-log.md`, `codeplans/ArchForge/report/2026-12-20-unchecked-modules-audit.md`, `2026-12-20-session-handoff.md` | `./gradlew verify`; `./gradlew generateOpenApi` | pending |

# Execution Log: unchecked-modules audit Low cleanups

- **T1 (`archforge-cli` Low)** — commit `94981bdd`
  - `DownCommand`: added `-y/--yes` and interactive `"YES"` confirmation before `-v/--volumes` wipes Docker volumes.
  - `InitCommand`: validates `--profile` (`dev|test|staging|prod`), runs `patchDevAndTest` only for `dev`/`test`, skips throwaway RSA keygen during dry-run.
  - `ModuleCommand.New`: verifies `settings.gradle.kts` exists even when `-d` is supplied.
  - `SkillsCommand.Remove`: checks `TOOLS.containsKey(tool)` and returns exit code `1` instead of throwing; `SkillInstaller.strip()` searches for `END` starting from `start + BEGIN.length()`.
  - `DevStack.ensureDependencies`: checks non-zero exit code of `pnpm install`.
  - `archforge-cli/build.gradle.kts`: removed hardcoded `version = "0.1.0-SNAPSHOT"` to inherit root `archforgeVersion`.
  - Verify: `./gradlew :archforge-cli:spotlessApply :archforge-cli:spotbugsMain :archforge-cli:test` → `BUILD SUCCESSFUL in 35s`.

- **T2 (`archforge-meta-designer` Low)** — commit `3b387b76`
  - `PostgresSchemaIntrospector`: switched `LIST_TABLES_SQL` to `obj_description(c.oid, 'pg_class')` and `LIST_COLUMNS_SQL` to `format('%I.%I', col.table_schema, col.table_name)::regclass`.
  - `MetaTableMigrationExporterImpl`: filtered to `APPLIED` migrations only, parsed Flyway version as `long`, rejected path separators/`..` and verified normalized parent containment.
  - `MetaTableDefinitionServiceImpl`: rejected path separators/`..` and verified normalized parent containment on exported YAML path.
  - `FsDefinitionSource`: filtered `Files::isRegularFile` and rejected symlinks escaping `dir.toRealPath()`.
  - `CodeGenModelFactory`: copied `columns` into mutable `new ArrayList<>(columns)` before `extensionRegistry.beforeBuildModel(...)`.
  - Tests: added `DefinitionSourceTest.fsSourceIgnoresSubdirectoriesAndRejectsEscapingSymlinks`, `MetaTableCodeGeneratorTest.supportsAuditExtensionWithImmutableColumnList`, `MetaTableMigrationExporterImplTest`.
  - Verify: `./gradlew :archforge-builtin:archforge-meta-designer:spotlessApply :archforge-builtin:archforge-meta-designer:spotbugsMain :archforge-builtin:archforge-meta-designer:test` → `BUILD SUCCESSFUL in 21s` (125 tests).

- **T3 (`JsonUtil` / `RedisUtil` / `MetaTableValidator` Low)** — commit `deb3d2c1` (+ SpotBugs test cleanup)
  - `JsonUtil`: redacted raw object payload from `to(...)` exception messages, guarded null `url`/`file`/`type` in catch blocks (and fixed `file:` label), switched `from`/`fromList`/`fromMap` to `StringUtils.isBlank`, returned `null` from `getAsJsonObject(null/blank, key)`.
  - `RedisUtil`: returned `0L` on null/empty collection in `deleteObject(Collection<String>)`, validated non-null `timeout` and `timeUnit` in `setCacheObject`.
  - `MetaTableValidator`: guarded null return from `dictionaryProvider.findItems(...)`, matched `optionValue.toString()` in `validateEnum`, returned `""` on null `PGobject.getValue()` / `Array.getArray()`, expanded `TIMESTAMPTZ_FORMATTER` to accept Postgres `+08`/`+0800`/space-before-offset and fractional seconds.
  - Tests: expanded `JsonUtilRegressionTest`, `RedisUtilTest`, `MetaTableValidatorTest`.
  - Verify: module `spotlessApply` + `spotbugsMain` + `test` all PASS.

- **T4 (Full Verification & OpenAPI Check)**
  - `./gradlew verify` → `BUILD SUCCESSFUL in 2m 22s` (311 actionable tasks; compile + spotless + checkstyle + Error Prone/NullAway + SpotBugs + ForbiddenApis + unit + integration + ArchUnit + JaCoCo floors all PASS).
  - `./gradlew generateOpenApi` → `BUILD SUCCESSFUL in 53s`, 0 diff on `spec/openapi.yaml`.

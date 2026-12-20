# Spec: fix Low findings from the 2026-12-20 unchecked-modules audit

Date: 2026-12-20 · Status: done 2026-12-21 (verified via `./gradlew verify`)

## Scope (3 clean module commits + verify)

- **T1 (`archforge-cli` Low)**:
  - `DownCommand`: require `YES` confirmation before `-v/--volumes` volume deletion (add `-y/--yes` to skip for scripts).
  - `ModuleCommand.New`: verify `settings.gradle.kts` exists when `-d` is passed.
  - `InitCommand`: validate `--profile` (`dev|test|staging|prod`), run `patchDevAndTest` only for `dev`/`test`, avoid generating a throwaway RSA keypair in dry-run.
  - `SkillsCommand.Remove`: validate `tool` against `TOOLS.containsKey(tool)` before invoking `SkillInstaller.remove`; fix `SkillInstaller.strip()` to search `END` from `start`.
  - `archforge-cli/build.gradle.kts`: remove hardcoded `version = "0.1.0-SNAPSHOT"` so it inherits root `archforgeVersion`.
  - `DevStack.ensureDependencies`: check non-zero exit code of `pnpm install`.
- **T2 (`archforge-meta-designer` Low)**:
  - `PostgresSchemaIntrospector`: replace raw `"` concatenation with `obj_description(c.oid, 'pg_class')` and `format('%I.%I', ...)::regclass`.
  - `MetaTableMigrationExporterImpl`: add post-resolve containment check (`target.normalize().startsWith(outputDir.normalize())`), export only `APPLIED` migrations, parse Flyway version as `long`.
  - `MetaTableDefinitionServiceImpl`: add post-resolve containment check on exported YAML file path.
  - `FsDefinitionSource`: require `Files::isRegularFile` (with `NOFOLLOW_LINKS` containment check).
  - `CodeGenModelFactory`: copy `columns` into a mutable `new ArrayList<>(columns)` before `extensionRegistry.beforeBuildModel(...)` so `AuditColumnExtension` never mutates an immutable caller list.
- **T3 (`JsonUtil` / `RedisUtil` / `MetaTableValidator` Low)**:
  - `JsonUtil`: stop printing raw payloads in `to(...)` exception messages (prevents leaking passwords/PII), guard null `url`/`file`/`type` in catch messages, return `null` from `getAsJsonObject(null, ...)`, use `StringUtils.isBlank` in `from`/`fromList`/`fromMap`.
  - `RedisUtil`: guard null/empty collection in `deleteObject(Collection<String>)` and null `timeout` in `setCacheObject`.
  - `MetaTableValidator`: guard null return from `dictionaryProvider.findItems(...)`, compare `optionValue.toString()` in `validateEnum`, handle null `PGobject.getValue()` / `sqlArray.getArray()` in formatters, accept space-before-offset & `+08` / `+0800` in `parseTimestampTz`.
- **T4**: `./gradlew verify`, close-out `execution-log.md`, update `codeplans`, push.

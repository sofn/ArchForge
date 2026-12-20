# Spec: fix Medium findings (M1–M17) from the 2026-12-20 unchecked-modules audit

Date: 2026-12-20 · Status: done 2026-12-20 (approved 2026-12-20)

## Background & Goals

All 3 Critical (C1–C3) and 11 High (H1–H11) findings from `../codeplans/ArchForge/report/2026-12-20-unchecked-modules-audit.md` are fixed and verified (`c8ae0666..284a1629`), along with 5 Medium/Low items fixed along the way (`M6` `ProcessRunner.runCapture` stderr deadlock, `M5a` `--db-password` newline rejection, `M15a` `FAIL_ON_TRAILING_TOKENS`, `MetaCommand` `DB_USERNAME`, and `NewCommand` regular file check).

This plan addresses the remaining **Medium** findings across `archforge-cli`, `archforge-meta-designer`, `JsonUtil`, `RedisUtil`, and `MetaTableValidator`.

## Scope

### In (T1–T9, one atomic commit per task, TDD for every behaviour change)

- **T1 (`archforge-cli` M1 — `McpServerMode` JSON-RPC 2.0 protocol correctness)**:
  - Parse incoming JSON-RPC lines with `JsonUtil` (Jackson 3) instead of substring `line.contains(...)`.
  - Ignore blank lines and JSON-RPC notifications (messages without an `id`, including `notifications/initialized`) without emitting a response.
  - Echo the request's actual `id` on both results and `-32601`/`-32700` errors.
  - Include MCP's required `inputSchema: {"type":"object","properties":{}}` on every tool in `tools/list`.
- **T2 (`archforge-cli` M2, M3, M4, M5 — `DevStack` & `SecretGenerator` env/PID/RSA consistency)**:
  - `DevStack.start()`: merge `.env` with `putIfAbsent` semantics so shell env vars (e.g. `DB_PASSWORD`) take precedence over `.env`, and explicitly pass the resolved `DB_PASSWORD`/`DB_USERNAME`; skip/warn when a service already has a live tracked PID instead of spawning duplicates and orphaning old processes.
  - `DevStack` PID tracking: store `<pid>:<startEpochMillis>` in `run/<name>.pid` and verify `ProcessHandle.info().startInstant()` matches before killing in `stop()` (preventing PID-reuse collateral kills).
  - `SecretGenerator.writeIdempotent()` & `readEnv()`: strip optional surrounding single/double quotes and `export ` prefixes consistently with Docker Compose; reuse an existing `RSA_PRIVATE_KEY` / `ARCH_FORGE_RSA_PRIVATE_KEY` (deriving `RSA_PUBLIC_KEY` via `RsaEncrypter.publicKeyOf`) so partial `.env` files never end up with mismatched keypairs; replace blank `KEY=` placeholder lines in place rather than duplicating them.
- **T3 (`archforge-cli` M7, M8, M9, M10, M11 — `LogsCommand`, `YamlConfigPatcher`, `TemplateWriter`, scaffold templates, `DoctorCommand`)**:
  - `LogsCommand --stack`: delegate to `ComposeSupport.logsStack(profile, follow, service)` using `stackBase(profile)` (includes `--env-file .env`), passing `-f` and `service` when provided.
  - `YamlConfigPatcher`: also patch `archforge-server-web/src/main/resources/application-dev.yaml` and normalize CRLF.
  - `TemplateWriter.write()`: check `Files.exists(target, LinkOption.NOFOLLOW_LINKS)` and open with `CREATE_NEW` to avoid following dangling symlinks.
  - `templates/new/build.gradle.kts` & `ModuleCommand`: apply Java 25 toolchain and `useJUnitPlatform()` to `subprojects {}`; when running `archforge module new` inside the ArchForge repo itself, emit `project(":archforge-common:...")` dependencies instead of unpublished external Maven coordinates.
  - `DoctorCommand.checkJava()`: catch `IllegalStateException` when `java` is missing from `PATH` and parse the actual version from `java -version` output rather than `System.getProperty("java.version")`.
- **T4 (`archforge-meta-designer` M12 — Schema evolution & DDL generation correctness)**:
  - `SchemaDiffEngine`: use `oldDef.unique` / `newDef.unique` (not `members.get(0).getUnique()`) when building composite index `SchemaChange`; order `DROP` before `RENAME` (so drop+rename to the same name succeeds); drop/re-apply `DEFAULT` safely around `ALTER_TYPE` (order `DROP DEFAULT` before `ALTER TYPE` and `SET DEFAULT` after); compare resolved SQL types (`oldType.equals(newType)`) to suppress spurious no-op `ALTER_TYPE` / false `dangerous = true`.
  - `ColumnTypeResolver`: use `parseBoolean(column, value)` for `BOOLEAN` defaults (so `"1"` renders `TRUE`, not `FALSE`), and append explicit `::boolean[]` / `::varchar(n)[]` casts on `BOOLEAN`/`STRING` array defaults so empty `"[]"` renders valid PostgreSQL `ARRAY[]::...`.
  - `MetaTableDdlGenerator` & `AlterTableDdlGenerator`: replace nonexistent `'chinese'` text search config in `FULLTEXT` indexes with PostgreSQL's built-in `'simple'` configuration.
- **T5 (`archforge-meta-designer` M13 & M14 — Codegen templates & search escaping)**:
  - Fix `MetaTableAdminServiceImpl` and `DefaultCodeGenTypeHandler` LIKE queries to escape `!`, `%`, `_` before binding `ESCAPE '!'`.
  - Fix `DefaultCodeGenTypeHandler`: stop assigning `LIKE` search to `JSON`/`GEO` (`JSONB` columns); set `@Column(name = "<columnCode>", nullable = ...)` from `col.isNullable()`.
  - Fix generated templates: `service.java.ftl` caps `pageSize` to `[1, 100]` and removes star imports / unused `StringUtils`; `controller.java.ftl` removes star imports; `update-request.java.ftl` drops `@NotNull` on body `id` (set from `@PathVariable`) and carries field validation annotations; `migration.sql.ftl` uses partial unique index (`WHERE deleted = 0`) instead of table-wide `UNIQUE`; `integration-test.java.ftl` adds `@Tag("slow")`; `form-index.vue.ftl` / `DefaultCodeGenTypeHandler` align `MULTI_IMAGE` serialization (`List<Long>` or JSON string consistently).
- **T6 (`archforge-meta-runtime` M15 — `MetaTableValidator` runtime & schema validation gaps)**:
  - `validateGeo`: verify `Double.isFinite` and geographic bounds (`lat` in `[-90, 90]`, `lng` in `[-180, 180]`); `validateJson` validates non-String values are serializable.
  - `validateReferenceTargets` & `validateReference`: require `REFERENCE` target column to be `BIGINT`-compatible (`id`, `INTEGER`, `FILE`, `IMAGE`, `REFERENCE`), add `AND deleted = 0` to existence query, and fail closed when `REFERENCE` columns exist without wired repositories.
  - `isEmpty`: treat whitespace-only strings and empty collections as empty for `required = true`; validate `MULTI_IMAGE` collection elements are integral fileIds.
  - Schema & runtime bounds: check `ENUM` length in `validateLength`, check `DECIMAL` effective scale (`scale == null ? 2 : scale`) against `precision`, enforce default `VARCHAR(255)` length and `DECIMAL` precision/scale at runtime, reject `unique = true` with `GIN`/`GIST`/`FULLTEXT`, and wrap `convertValue` errors as `MetaTableException` (400 instead of 500 on invalid search filters).
- **T7 (`archforge-infrastructure` M16 — `RedisUtil` null safety, key scan guard, atomic `setCacheSet`)**:
  - `RedisUtil.expire(String, long)`: return `Boolean.TRUE.equals(expire(key, timeout, TimeUnit.SECONDS))` (no unboxing NPE).
  - `RedisUtil.keys(String pattern)`: reject blank pattern, cap scanned keys at a safe default limit (e.g. `10_000`) to prevent heap OOM, and return `Collections.emptySet()` if `execute(...)` returns `null`.
  - `RedisUtil.setCacheSet(String, Set<T>)`: guard null/empty set and issue a single `setOperation.add(dataSet.toArray())` call instead of an element-by-element loop.
- **T8 (`archforge-common-base` M17 — `JsonUtil` resource safety, `toFile`, and `update` encoding)**:
  - `from(URL, ...)`: close `InputStream` via `try-with-resources` with explicit connect/read timeouts (`URLConnection`).
  - `toFile(...)`: close `SequenceWriter` / write proper JSON arrays (`mapper.writeValue(writer, list)`) so `null` and `List` serialize as valid JSON without leaking `JsonGenerator`.
  - `update(...)` / `add(...)`: use `node.set(key, mapper.valueToTree(value))` in `default ->` instead of double-encoding objects as strings, and guard `!(node instanceof ObjectNode)` with a clear exception.
- **T9 (Full verification & close-out)**:
  - `./gradlew verify`, `./gradlew generateOpenApi` + client SDK check if changed, archive `execution-log.md`, update `codeplans/ArchForge/report/2026-12-20-unchecked-modules-audit.md` and `2026-12-20-session-handoff.md`, push.

### Out

- Low severity cleanups from the 2026-12-20 audit (optional future pass).
- Full NullAway `@NullMarked` scaffolding of generated standalone modules (requires template `package-info.java` generation + generated DTO redesign — keep generated templates clean of star imports, unused imports, and missing `@Tag("slow")`).

## Risks & Open Questions

- **T4 (`FULLTEXT` `'chinese'` → `'simple'`)**: PostgreSQL's built-in `'simple'` config works out of the box on standard `postgres:17-alpine` without requiring `zhparser`; check `MetaTableDdlGeneratorTest` / `AlterTableDdlGeneratorTest` for any assertions expecting `'chinese'` and update them accordingly.
- **T6 (`isEmpty` whitespace-only for `required = true`)**: matches `@NotBlank` semantics on required `STRING`/`TEXT` fields; verify all existing `MetaTable*` tests pass.
- **T8 (`JsonUtil.update` object encoding)**: callers previously received double-encoded JSON strings; check `JsonUtilTest.groovy` to ensure compatibility.

## HARD-GATE Confirmations

- [x] Contract-sync rule checked (`./gradlew generateOpenApi` in T9)
- [x] No deleted-API resurrection
- [x] Verification matrix planned (`tasks.md` Verify column + full `./gradlew verify`)

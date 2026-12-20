# Spec: fix Critical (C1–C3) and High (H1–H11) findings from the 2026-12-20 unchecked-modules audit

Date: 2026-12-20 · Status: done 2026-12-20 (approved 2026-12-20)

## Background & Goals

The 2026-12-20 deep audit of the four previously unchecked backend areas (`archforge-cli`, `archforge-meta-designer`, `JsonUtil`, `RedisUtil`, `MetaTableValidator` — full report in `../codeplans/ArchForge/report/2026-12-20-unchecked-modules-audit.md`) surfaced **3 Critical** and **11 High** defects. This plan fixes all 3 Critical and 11 High findings with failing-test-first TDD, one atomic commit per logical task.

## Scope

### In (T1–T11, Critical first then High)

- **T1 (C1 — Decimal default 32-bit overflow OOM DoS)**:
  - Cast `(long) decimal.precision() - (long) decimal.scale() > MAX_DEFAULT_DECIMAL_DIGITS` and reject `decimal.scale() < -MAX_DEFAULT_DECIMAL_DIGITS` in both `MetaTableValidator.validateDefaultValue` (including `ARRAY(DECIMAL)` elements) and `ColumnTypeResolver.parseDecimal`.
  - Unit tests: `"1e2147483647"` and `"[1e2147483647]"` rejected with `MetaTableException` / `IllegalArgumentException` without OOM.
- **T2 (C2 — `MetaTableCodeGenerator` arbitrary directory deletion & symlink escape)**:
  - Reject `backendOutputDir` / `frontendOutputDir` equal to `projectRoot` (or containing `.git` / non-generated repository roots); resolve the nearest existing ancestor via `toRealPath()` inside `isWithinProjectRoot` to block symlink escapes.
  - Validate `table.getTableCode()` via `SqlIdentifier.validateTableCode` at the start of `generate()`.
  - Enforce post-resolve containment (`target.normalize().startsWith(baseDir)`) on every written file in `renderAll()`, and check `src/api/<tableCode>.ts` / `src/router/modules/<tableCode>.ts` when `overwrite == false`.
- **T3 (C3 — Codegen template injection in Java, SQL, TS, Vue)**:
  - Validate `CodeGenOptions.basePath` against `^/[a-zA-Z0-9/_-]+$` (reject quotes, backslashes, backticks, newlines, `${...}`).
  - Add context-specific escaping helpers in `CodeGenModelFactory` / `DefaultCodeGenTypeHandler` (`escapeJava`, `escapeSqlString`, `escapeSqlComment`, `escapeJsonString`, `escapeJsString`, `escapeHtmlAttr`), fixing `DefaultCodeGenTypeHandler.escape()` to escape `\` and control chars too, and use them across all `.ftl` templates (`controller`, `error-code`, `project-module`, `menu.sql`, `migration.sql`, `api.ts`, `route.ts`, `hook.tsx`, `index.vue`, `form-index.vue`).
- **T4 (H1 — `menu.sql.ftl` privilege escalation & V18 contract)**:
  - Bind generated module menus/buttons to `role_id = 1` (admin) instead of `role_id = 2` (common); change button `menu_type` from `0` to `1` per V18; escape `_` in `LIKE` or match exact `permission = '${tableCode}:...'` / `IN (...)`.
- **T5 (H2 — `MetaTableAdminServiceImpl.update()` non-DDL edits, drop+re-add flush, audit preservation)**:
  - Persist column metadata updates even when `SchemaDiffEngine.diff()` returns zero DDL changes (removing the early return that dropped column edits).
  - Call `metaColumnRepository.flush()` after soft-deleting removed columns before inserting new columns so drop+re-add of the same `columnCode` does not violate `uq_meta_table_column`.
  - Merge incoming updates onto existing managed `MetaColumn` entities (preserving `creatorId`/`createTime` and setting `updaterId = operatorId` and `tableId = id`).
- **T6 (H3 — `MetaTableImportServiceImpl` `arrayElementType`, `NOT NULL DEFAULT`, `table_code` collision)**:
  - Propagate `arrayElementType` through `TableImportPreview.PreviewColumn` and `toMetaColumn()`.
  - Set `column.setNullable(rawColumn.nullable())` directly from PostgreSQL `is_nullable` rather than inverting `required`.
  - Check global `table_code` uniqueness (including soft-deleted rows) in `preview()` / `importTable()` and `MetaTableAdminServiceImpl.create()`, returning a clear `MetaTableException` instead of raw `DataIntegrityViolationException`.
- **T7 (H4 — `RedisUtil.setCacheList` varargs bug)**:
  - Fix `RedisUtil.setCacheList` to pass `Collection<Object>` (`new ArrayList<>(dataList)`) — returning `0` on null/empty list — so elements are pushed individually rather than wrapped as a nested list.
- **T8 (H5 & H6 — `JsonUtil` Jackson 3 fixes + `ALLOW_NON_NUMERIC_NUMBERS` / `SensitiveJacksonModule` isolation)**:
  - Fix `getAsObject` and `getAsList` to use `mapper.convertValue(jsonNode, javaType/collectionType)`; fix `getAsBigInteger` to return `BigInteger.ZERO` instead of `new BigInteger("0.0")`; guard `NullNode` in `getAs*` and `isJson("")`.
  - Remove `JsonReadFeature.ALLOW_NON_NUMERIC_NUMBERS` from default read features.
  - Per Open Question: split `JsonUtil` internal/persistence `ObjectMapper` (no `SensitiveJacksonModule`) from HTTP response `ObjectMapper` (with `SensitiveJacksonModule`, wired as `@Primary` in `JacksonConfig`), or keep opt-in so JPA converters (`AbstractJsonConverter`) never persist masked PII.
- **T9 (H7 & H8 — `MetaTableValidator` array parsing crash & exact integral coercion)**:
  - Fix `parseArrayElements` (and `ColumnTypeResolver`) to check `e.length() >= 2` before stripping quotes, reject `null` elements cleanly with `MetaTableException`, and parse JSON arrays via Jackson so commas inside quoted strings stay intact.
  - Fix `validateFileReference` / `parseLong` to reject non-integral `Double`/`Float`/`NaN`/`Infinity` and out-of-range `BigInteger` (using `longValueExact()`).
- **T10 (H9 & H10 — `archforge-cli` secret leak in argv & `0600` file permissions)**:
  - Update `ComposeSupport.syncDbPassword` to pass the password via stdin (`psql -v ON_ERROR_STOP=1` with `ProcessRunner.runWithStdin` or `-e` + psql variable) instead of `-c "ALTER USER ... WITH PASSWORD '...'"`, and redact secret commands in `ProcessRunner`.
  - Enforce POSIX `0600` permissions (with non-POSIX fallback) when creating/writing `.env` (`SecretGenerator`, `DbPasswordResolver`) and `backup/db/*.sql` (`DbCommand`).
- **T11 (H11 — `archforge-cli` `MetaCommand` arg injection & `NewCommand`/`ModuleCommand` `--group`/`--package` validation)**:
  - Validate `MetaCommand` `--table` against `^[a-zA-Z0-9_-]+$` and pass `dir`/`table`/`apply` via environment variables (`SPRING_APPLICATION_JSON` or `ARCH_FORGE_META_SYNC_*`) or properly quoted tokens instead of raw space-joined `--args=`.
  - Validate `--group` (`^[a-zA-Z0-9_.-]+$` with no `..` / leading-trailing dot) and `--package` (valid Java package identifiers, rejecting keywords) in `NewCommand` and `ModuleCommand`, normalizing hyphens when deriving default package from `--group`.
- **T12 (Full verification & close-out)**:
  - `./gradlew verify`, `./gradlew generateOpenApi` diff check, update `execution-log.md` and `codeplans/ArchForge/report/2026-12-20-unchecked-modules-audit.md`.

### Out

- Medium & Low findings from the 2026-12-20 audit (M1–M17, Low items) — tracked in the audit report for a follow-up round.

## Risks & Open Questions

- [x] **H6 (`JsonUtil` vs HTTP `ObjectMapper` split)** → approved **A** (Recommended: clean `JsonUtil` persistence/utility mapper without `SensitiveJacksonModule` / `ALLOW_NON_NUMERIC_NUMBERS`, plus `JsonUtil.httpObjectMapper()` with `SensitiveJacksonModule` wired as `@Primary` in `JacksonConfig`).
- [x] **Approval & push** → approved 2026-12-20; proceed with TDD implementation, `./gradlew verify`, and push to `main`.

## HARD-GATE Confirmations

- [x] Contract-sync rule checked (`./gradlew generateOpenApi` in T12)
- [x] No deleted-API resurrection
- [x] Verification matrix planned (`tasks.md` Verify column + full `./gradlew verify`)

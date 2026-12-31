# Code generator — how it works

- **Input**: a meta-table definition (`TableDefinition`, YAML). `MetaTableDefinitionCodec` is Spring-free; the
  offline path is `CodeGenCli` → `MetaTableValidator` (no repositories wired) → `MetaTableCodeGenerator`.
- **Model**: `CodeGenModelFactory.buildModel` — one map per table; per column `DefaultCodeGenTypeHandler.enrich`
  decides Java/TS/SQL types, validators, JPA annotations and query comparison flags. A new column type is a new branch
  there plus its imports (`imports`, `jpaImports`, `validatorImports` — templates never star-import).
- **Templates**: `archforge-builtin/archforge-meta-designer/src/main/resources/templates/codegen/*.ftl`. `renderBackend` maps template
  → path; `package-info.java.ftl` is rendered once per package.
- **Plan before write**: everything is rendered to strings, compared with `.archforge/codegen.json`
  (`CodeGenManifest`, versioned fingerprints), then written. Java formatting between tokens is ignored;
  literal/comment contents and token boundaries remain significant. Non-Java files are compared byte for byte. Actions: `CREATE`, `UPDATE`, `UNCHANGED`,
  `SKIPPED_MODIFIED`. Nothing is deleted.
- **The gate**: `archforge-codegen-golden` is the generator's output for
  `archforge-builtin/archforge-meta-designer/src/test/resources/codegen/golden_item.yaml`, committed and built under every gate.
  `GoldenModuleFreshnessTest` fails when templates and golden differ. Changing a template means:
  `./gradlew :archforge-builtin:archforge-meta-designer:test --tests '*GoldenModuleFreshnessTest*' -Pgolden.update=true`,
  `./gradlew :archforge-codegen-golden:spotlessApply`, then `./gradlew :archforge-codegen-golden:build`.
- **Query and pagination**: generated internal typed `@Query` criteria use `QueryHelp`; lists return common-base
  `PageResponse<T>`. ID reads and commands use the same owner/department scope as list queries, choosing the same
  minimum-sort marked columns as meta-runtime.
- **Entry points**: `archforge meta generate` (CLI, preview by default; `--apply` writes), `codegen_plan` (MCP preview),
  `codegen_generate` (MCP, only `apply: true` writes),
  `POST /admin/meta-table/{tableCode}/generate` (admin UI; `arch-forge.designer.enabled`, dev/test only).
- **Migrations**: `archforge db migrate --target all` and MCP `migration_apply` (`target: "all"`) preview local files
  without connecting to a database; applied/pending state is unknown. Explicit `--apply` / `apply: true` executes
  the module-aware aggregate with independent history tables.
- **Legacy manifests**: unchanged current files acquire the new fingerprint prefix; older edited/different files
  remain skipped even across repeated refresh. Port required changes by hand; do not replace applied migrations.
- Decision record: ADR-0016 (module shape), ADR-0017 (generator), ADR-0022 (pagination and bounded tooling).

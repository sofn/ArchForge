# Code generator — how it works

- **Input**: a meta-table definition (`TableDefinition`, YAML). `MetaTableDefinitionCodec` is Spring-free; the
  offline path is `CodeGenCli` → `MetaTableValidator` (no repositories wired) → `MetaTableCodeGenerator`.
- **Model**: `CodeGenModelFactory.buildModel` — one map per table; per column `DefaultCodeGenTypeHandler.enrich`
  decides Java/TS/SQL types, validators, JPA annotations and search predicates. A new column type is a new branch
  there plus its imports (`imports`, `jpaImports`, `validatorImports` — templates never star-import).
- **Templates**: `archforge-meta-designer/src/main/resources/templates/codegen/*.ftl`. `renderBackend` maps template
  → path; `package-info.java.ftl` is rendered once per package.
- **Plan before write**: everything is rendered to strings, compared with `.archforge/codegen.json`
  (`CodeGenManifest`, whitespace-insensitive fingerprints), then written. Actions: `CREATE`, `UPDATE`, `UNCHANGED`,
  `SKIPPED_MODIFIED`. Nothing is deleted.
- **The gate**: `archforge-codegen-golden` is the generator's output for
  `archforge-meta-designer/src/test/resources/codegen/golden_item.yaml`, committed and built under every gate.
  `GoldenModuleFreshnessTest` fails when templates and golden differ. Changing a template means:
  `./gradlew :archforge-builtin:archforge-meta-designer:test --tests '*GoldenModuleFreshnessTest*' -Pgolden.update=true`,
  `./gradlew :archforge-codegen-golden:spotlessApply`, then `./gradlew :archforge-codegen-golden:build`.
- **Entry points**: `archforge meta generate` (CLI), `codegen_plan` (MCP, dry-run only),
  `POST /admin/meta-table/{tableCode}/generate` (admin UI; `arch-forge.designer.enabled`, dev/test only).
- Decision record: ADR-0016 (module shape), ADR-0017 (generator).

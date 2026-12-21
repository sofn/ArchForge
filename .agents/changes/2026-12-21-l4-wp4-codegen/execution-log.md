# Execution Log: WP-4 codegen overhaul

## 2026-12-21 — round 1

**Changed**:
- ADR-0017 + index; `CodeGenOptions` (basePackage/errorModuleCode/dryRun/@Nullable frontend), `CodeGenModelFactory`
  (packageBase, moduleId, hasOptionalColumns, full entityImports, searchable/listVisible imports, bounded
  `resolveErrorModuleCode`, `/admin/<slug>` default path), `CodeGenManifest`, `GeneratedResult` actions,
  `MetaTableCodeGenerator` (render-to-string, package-info x7, optional frontend, dry-run, manifest actions, no
  delete), `DefaultCodeGenTypeHandler` (explicit `ZoneId.systemDefault()` in date defaults), templates
  (entity/dto/service/controller/dao/errors/build/test/integration/AGENTS/package-info/ModuleArchitectureTest).
- `golden_item.yaml`, `GoldenModuleFreshnessTest`, `archforge-codegen-golden/**` (28 files + `.archforge/codegen.json`),
  settings/repos/docs/error-codes registration.
- `internal/codegen/CodeGenCli` (+ `package-info`), meta-designer `codegen` Gradle task and forbiddenapis annotation
  dependency, `MetaCommand.generate` + tests, `MetaTableGenerateCliRunner` deleted, designer default base path.
- `add-business-module` skill, `codegen_plan` MCP tool + test, `tech-codegen.md`, knowledge index, module-governance
  and CLI README; ArchForgeDocs EN/ZH meta-table code-generation sections (`53108eb` on docs branch).

**Commands**:
```
$ ./gradlew :archforge-builtin:archforge-meta-designer:test --tests '*GoldenModuleFreshnessTest*' -Pgolden.update=true
BUILD SUCCESSFUL in 15s
# golden generated: build.gradle.kts, AGENTS.md, 20 main sources incl. 7 package-info, 3 tests, 2 migrations

$ ./gradlew :archforge-codegen-golden:compileJava :archforge-codegen-golden:compileTestJava \
            :archforge-codegen-golden:checkstyleMain :archforge-codegen-golden:checkstyleTest \
            :archforge-codegen-golden:spotbugsMain :archforge-codegen-golden:test -PexcludeTags=slow
BUILD SUCCESSFUL in 20s   # after fixing timezone defaults + null-safe escapeLike in the template

$ ./gradlew :archforge-builtin:archforge-meta-designer:test --tests '*GoldenModuleFreshnessTest*'
BUILD SUCCESSFUL in 6s

# negative freshness probe (temporary comment in service.java.ftl)
GoldenModuleFreshnessTest > theCommittedGoldenModuleIsWhatTheGeneratorProduces() FAILED
probe-exit=1

$ ./gradlew :archforge-builtin:archforge-meta-designer:test --tests '*CodeGenManifestTest*' \
            --tests '*MetaTableCodeGeneratorTest*' --tests '*CodeGenCliTest*'
BUILD SUCCESSFUL in 26s

$ ./gradlew -q :archforge-builtin:archforge-meta-designer:codegen --args="--table cms_category --dry-run --json"
{"tableCode":"cms_category","module":"archforge-module-cms-category","dryRun":true,"actions":[...],"followUps":[...]}

$ ./archforge meta generate --table cms_category --out build/codegen-demo/archforge-module-cms-category
# plan/created module; edit build.gradle.kts, refresh --dry-run:
1 SKIPPED_MODIFIED  build/codegen-demo/.../build.gradle.kts   (only file modified)
26 UNCHANGED

$ printf ... | ./archforge mcp ... codegen_plan cms_category
isError= False
{"tableCode":"cms_category","module":"archforge-module-cms-category","dryRun":true,...}
```
**Findings**: current `MetaTableValidator` requires `dictCode` on ENUM columns, so `golden_item.yaml` sets
`dictCode: "golden_state"` alongside inline options. `SuppressForbidden` in forbiddenapis 3.11 is a marker
annotation without attributes; `de.thetaphi:forbiddenapis:3.11` was added as a `compileOnly` dependency of
meta-designer. `CodeGenModelFactory` needed a local for `options.getBasePackage()` to satisfy SpotBugs NP
(SpotBugs did not narrow across repeated getter calls).
**Warnings**: pre-existing Checkstyle warning in `DefaultCodeGenTypeHandler` switch (non-blocking); `spotlessApply`
formatted new Java sources.
**Skipped**: G-25 (generated IT still uses `create-drop`), explicitly out of this round.
**Services**: none.

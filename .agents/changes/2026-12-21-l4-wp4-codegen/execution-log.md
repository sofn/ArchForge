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

## 2026-12-21 — round 2: fresh-session acceptance (T4.5 Step 4)

**Changed**: none in this repo (acceptance ran in a temporary worktree `/tmp/archforge-e2e-supplier`, branch
`e2e/supplier`, then discarded).

**Prompt given**: "在 ArchForge 里加一个‘供应商’业务模块：表 `supplier`，字段 name（必填、唯一、64）、contact（可选、64）、rating（整数，可选）。要求有‘停用/启用’两个动作，停用的供应商不能再被编辑。"

**Commands** (agent transcript, trimmed):
```
# read add-business-module SKILL.md, AGENTS.md, table.schema.json, error-codes.md
./archforge meta generate --table supplier --dry-run                      # 26 CREATE, nothing written
./archforge meta generate --table supplier --error-module-code 8          # generated archforge-module-supplier
./archforge meta generate --table supplier --error-module-code 8 --refresh --dry-run
./archforge meta generate --table supplier --error-module-code 8 --refresh # only 3 UPDATE files
./gradlew spotlessApply :archforge-module-supplier:compileJava :archforge-module-supplier:compileTestJava \
          :archforge-module-supplier:checkstyleMain :archforge-module-supplier:checkstyleTest \
          :archforge-module-supplier:test                        -> BUILD SUCCESSFUL
python3 scripts/check-error-codes.py docs/specs/error-codes.md   -> OK: 7 ErrorCode enums all documented
./archforge verify --docker-less --json
{"result":"PASS","dockerLess":true,"failedTasks":[],"failedTests":[],"coverageViolations":[],"log":"/tmp/archforge-e2e-supplier/build/verify.log"}
```
**Findings**: agent loaded `add-business-module`, wrote `supplier.yaml`, used dry-run/generate/refresh, wired
settings/server-admin/Application/repos/error-codes, implemented `disable()`/`enable()` on `Supplier`, blocked edits
when disabled (`SUPPLIER_DISABLED`), added `V3__supplier_actions.sql`, entity/service tests, and reached PASS
without asking questions. Temporary worktree and branch removed.
**Warnings**: acceptance did not run `generateOpenApi` (Docker was not used in that session; main branch's
`generateOpenApi` was separately verified with 0 diff).
**Skipped**: none.
**Services**: none.

## Metrics at archive

| Metric (since 2026-12-01) | Value |
|---|---|
| Commits | 128 |
| Fix share | 57/128 (44%) |
| Reverts | 0 |
| Traced commits | 1/128 (0%) |
| Commits per change | 1 |
| Changes done | 16 |
| Reviewed changes | 6/16 |
| Tier mix | T2: 6, unset: 10 |

# Tasks: WP-4 codegen overhaul

| # | Task | Files (exact paths + signatures) | Verify | Status |
|---|------|----------------------------------|--------|--------|
| T4.1 | Golden-path templates + bounded error codes (G-21/G-24) | `docs/adr/0017-*.md`, `CodeGenOptions`, `CodeGenModelFactory`, `MetaTableCodeGenerator`, 13 backend templates + 3 new, `MetaTableCodeGeneratorTest`, `check-error-codes.py`, `docs/specs/error-codes.md`, `MetaTableDesignerController`, `MetaTableGenerateRequest` | meta-designer tests + compile/checkstyle | done |
| T4.2 | Golden module + freshness test (G-21) | `golden_item.yaml`, `GoldenModuleFreshnessTest`, `archforge-codegen-golden/**`, `settings.gradle.kts`, `repos.yaml`, `docs/specs/{directory,error-codes}.md`, meta-designer build config | golden module gates + freshness positive/negative | done |
| T4.3 | Offline generation entry (G-22/G-26) | `internal/codegen/CodeGenCli`, `GeneratedResult.actions`, `MetaTableCodeGenerator` dry-run/optional frontend, meta-designer `codegen` task, `MetaCommand.Generate`, `MetaCommandTest`, delete `MetaTableGenerateCliRunner` | `CodeGenCliTest`, `MetaCommandTest`, gradle + CLI dry-run | done |
| T4.4 | Manifest-planned safe regeneration (G-23) | `CodeGenManifest`, `CodeGenManifestTest`, `MetaTableCodeGenerator` write loop, golden `.archforge/codegen.json` | manifest tests + CLI refresh dry-run demo | done |
| T4.5 | Agent golden path (G-14) | `.agents/skills/add-business-module/SKILL.md`, `index.yaml`, `McpServerMode` `codegen_plan`, `McpServerModeTest`, `.agents/knowledge/tech-codegen.md`, `index.md`, module-governance, CLI README, ArchForgeDocs EN/ZH meta-table pages | CLI tests, `AgentAssetsConsistencyTest`, MCP e2e, fresh-session acceptance | done |

Status values: `pending` / `in_progress` / `done` / `blocked(<reason>)`

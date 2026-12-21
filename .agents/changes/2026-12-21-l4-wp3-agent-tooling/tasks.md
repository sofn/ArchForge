# Tasks: WP-3 agent tooling

| # | Task | Files (exact paths + signatures) | Verify | Status |
|---|------|----------------------------------|--------|--------|
| T3.1 | Wrapper JDK detection + stdout clean (G-17) | `archforge` | `bash -n`, `./archforge --version` | done |
| T3.2 | `archforge verify` normalized summary (G-03) | `VerifyCommand.java`, `VerifyCommandTest.java`, `ArchForgeCli.java`, `archforge-cli/README.md`, `AGENTS.md` | CLI tests + `./archforge verify --docker-less --json` | done |
| T3.3 | MCP `tools/call` + `.mcp.json` (G-15) | `McpServerMode.java`, `McpServerModeTest.java`, `.mcp.json`, README | MCP tests + stdio e2e | done |
| T3.4 | Real `skills install` + docs (G-16) | `SkillInstaller.java`, `SkillInstallerTest.java`, `SkillsCommand.java`, `.gitignore`, `archforge-cli/README.md`, `CLAUDE.md`, ArchForgeDocs 4 pages | CLI tests + install/remove e2e | done |

Status values: `pending` / `in_progress` / `done` / `blocked(<reason>)`

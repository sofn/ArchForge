# Spec: WP-3 agent tooling

Date: 2026-12-21 · Status: done · Tier: T2

## Background & Goals

Close G-03, G-15, G-16, G-17: make the CLI usable from an agent without guessing — wrapper finds JDK 25, `verify`
returns a normalized summary, MCP `tools/call` works for read-only/verification commands, `skills install` actually
mirrors `.agents/` into `.claude/`.

## Current State (verified)

- `archforge` only checked `java` on PATH and sent rebuild output to stdout (corrupts MCP stdio).
- `McpServerMode` had no `tools/call` (answered `-32601`), `tools/list` described tools by their own name with empty
  schemas, and listed destructive names (`up`, `down`, `db_backup`, `db_recovery`).
- `SkillInstaller.install` appended a 4-line block into `CLAUDE.md` / `AGENTS.md`; README documented removed
  `--tool` flag (also wrong in ArchForgeDocs four pages).
- CLI had no `verify` command; failed Gradle builds produced thousands of lines with no normalized summary.

## Scope

### In
- `archforge` wrapper: JDK resolution via `JAVA_HOME` → PATH → `/usr/libexec/java_home -v 25`; rebuild output on stderr.
- `VerifyCommand` (`archforge verify [--docker-less] [--json]`) + tests + docs.
- `McpServerMode` `tools/call` with `project_info`, `skill_list`, `doctor`, `status`, `verify`, `meta_check`;
  `.mcp.json` registration.
- `SkillInstaller` mirroring `.agents/{skills,agents,commands}` into `.claude/` with a manifest; cursor rule;
  native tools (devin/codex) write nothing; `SkillsCommand` messages; `.gitignore`; docs in ArchForge + ArchForgeDocs.

### Out
- `archforge.bat` (Windows has no equivalent probing; CI does not cover it).
- Exposing mutating commands over MCP (`up`, `down`, `db restore`, `skills install` remain human-run).

## Business Rules

- Under `archforge mcp`, stdout is the JSON-RPC channel only; tool calls re-run the CLI jar as a child process.
- An unknown tool name returns `-32602`; a failing tool command returns a tool result with `isError: true`, not a
  protocol error.
- `skills remove claude` deletes only files listed in `.claude/.archforge-skills` and prunes empty dirs it created;
  never touches user files outside `.claude/`.

## Data & API Changes

- Contract: none.
- DB: none.
- Config: `.mcp.json` (project-level MCP server registration).

## Open Questions

- [x] D-7 not required by this WP (trailer convention handled in WP-5).

## HARD-GATE Confirmations

- [x] Contract-sync rule checked (no API change).
- [x] No deleted-API resurrection.
- [x] Verification matrix planned: CLI tests, wrapper smoke, MCP e2e, `archforge verify --docker-less --json`.

## Risks

- `ProcessHandle.current().info().command()` may be empty in some containers; falls back to `java` on PATH (known
  limitation, recorded in execution log).

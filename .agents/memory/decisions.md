# Decisions — session-level decision log

Architecture-level decisions belong in `docs/adr/`. This file logs smaller, session-made choices that future agents should not silently undo.

| Date | Decision | Context |
|------|----------|---------|
| 2026-09-13 | `.agents/` is the single canonical AI-asset dir; tool-specific configs are thin pointers | multi-tool compatibility (Devin/Claude/Codex/OpenCode) |
| 2026-09-13 | Change plans live in `.agents/changes/` inside the repo, not an external repo | external-repo references proved fragile (plans written to wrong path) |
| 2026-09-13 | sa-token super-admin wildcard is `"*"`, not `"*:*:*"` | per-segment literal matching fails on single-segment perms |
| 2026-09-13 | Meta-table import uses dual-layer defense: compatibility reason + independent fail-fast in `importTable` | preview path alone is refactorable away |
| 2026-12-21 | Coverage floors are enforced on the unfiltered suite only; `-PexcludeTags` / `-Ptags` runs skip them | the Docker-less `verify` was red on a clean `main` (ADR-0014) |
| 2026-12-21 | A skill is a directory `.agents/skills/<name>/SKILL.md` with `name` + `description` frontmatter; `AgentAssetsConsistencyTest` enforces it | flat `.md` skills were never offered to an agent |
| 2026-12-21 | CODEOWNERS is the list of paths an agent may propose but not merge (gates, AI assets, contract, ADRs) | anti-bypass rules were prose only |

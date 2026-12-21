# Decisions — session-level decision log

Architecture-level decisions belong in `docs/adr/`. This file logs smaller, session-made choices that future agents should not silently undo.

| Date | Decision | Context |
|------|----------|---------|
| 2026-09-13 | `.agents/` is the single canonical AI-asset dir; tool-specific configs are thin pointers | multi-tool compatibility (Devin/Claude/Codex/OpenCode) |
| 2026-12-21 | Change archives live in `../codeplans/ArchForge/changes/` (outside this repo); the in-repo `.agents/changes/` directory was removed | owner moved archives out of the repo so plans and progress live in codeplans |
| 2026-09-13 | sa-token super-admin wildcard is `"*"`, not `"*:*:*"` | per-segment literal matching fails on single-segment perms |
| 2026-09-13 | Meta-table import uses dual-layer defense: compatibility reason + independent fail-fast in `importTable` | preview path alone is refactorable away |
| 2026-12-21 | Coverage floors are enforced on the unfiltered suite only; `-PexcludeTags` / `-Ptags` runs skip them | the Docker-less `verify` was red on a clean `main` (ADR-0014) |
| 2026-12-21 | A skill is a directory `.agents/skills/<name>/SKILL.md` with `name` + `description` frontmatter; `AgentAssetsConsistencyTest` enforces it | flat `.md` skills were never offered to an agent |
| 2026-12-21 | CODEOWNERS is the list of paths an agent may propose but not merge (gates, AI assets, contract, ADRs) | anti-bypass rules were prose only |
| 2026-12-21 | Change-level CI gates compare against "main before this change" on push and PR; `oasdiff` runs with `--fail-on ERR` (ADR-0015) | direct pushes bypassed PR-only gates and the contract gate could not fail |
| 2026-12-21 | L4 business modules are self-contained: `api.{domain,dto,errors}` + `internal.{dao,service,web}`; task is the reference (ADR-0016) | four contradictory module shapes confused agents and the generator |
| 2026-12-21 | Frozen ArchUnit rules are keyed by description text — never edit a frozen rule's `because(...)` or package list | editing a frozen rule's text loses its frozen baseline |
| 2026-12-21 | The autonomy tier is what `scripts/change-tier.py` prints from `.github/CODEOWNERS` — not a judgement call | mechanical, reviewable human-approval boundary |
| 2026-12-21 | A change is done only with an independent reviewer's approving verdict in `review.md` | "reviewed" was a step in a diagram with no record |
| 2026-12-21 | Every commit of a change carries `Change: ../codeplans/ArchForge/changes/<dir>` as its last line (never `Co-Authored-By`) | links commits to specs and feeds `scripts/ai-metrics.py` |

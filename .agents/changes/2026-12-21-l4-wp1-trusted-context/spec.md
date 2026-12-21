# Spec: WP-1 trusted context — loadable AI assets, accurate standards, owned gates

Date: 2026-12-21 · Status: done · Tier: T2

## Background & Goals

Close G-06, G-07, G-08, G-09, G-10 of the L4 assessment: an agent must be able to load the skills and reviewer
personas, read standards that agree with the gates, and see that gate configuration is owned.

## Current State (verified)

- `.agents/skills/` had three flat `.md` files (not loadable as `<name>/SKILL.md`), four broken-link targets in
  `backend-api-design.md`/`cross-module-change.md`, and `archforge-project-standard/SKILL.md` had no frontmatter.
- `.agents/agents/{spec-reviewer,code-quality-reviewer}.md` had no frontmatter name/description.
- `.agents/skills/index.yaml` pointed `backend-standard` at an existing pointer and used old flat paths.
- `.github/CODEOWNERS` protected a retired `/skills/` path and omitted `/.agents/`, `AGENTS.md`, `CLAUDE.md`,
  `config/`, `.github/`, `build.gradle.kts`, `docs/adr/` and architecture tests.
- `.agents/skills/archforge-project-standard/standard.md` had 13 statements contradicted by the code/gates.
- `CLAUDE.md` duplicated `AGENTS.md`; `AGENTS.md` carried a growing breaking-changes list.

## Scope

### In
- `AgentAssetsConsistencyTest` (6 tests) as the regression guard; test inputs declared on server-admin `test`.
- Convert skills to directories with frontmatter; repair links; add reviewer frontmatter; remove obsolete installer.
- CODEOWNERS covering AI assets and gate configuration; `/.agents/changes/` explicitly unowned.
- Bring `standard.md`, `CLAUDE.md`, `docs/specs/security.md`, READMEs back in line with the code.
- Move breaking changes to `docs/breaking-changes.md`; make `CLAUDE.md` a thin `@AGENTS.md` pointer (D-3 approved);
  add Build Commands + Code Style to `AGENTS.md`; record decisions and language rule (D-6 approved).

### Out
- No `src/main` code changes; no sibling repository changes.

## Business Rules

- Every `.agents/skills/<name>/SKILL.md` carries frontmatter `name: <dir>` and a trigger description >= 40 chars.
- All relative markdown links under `AGENTS.md`, `CLAUDE.md`, `CONTRIBUTING.md`, READMEs, `docs/`, `.agents/`
  (excluding change archives) resolve.
- Every non-glob CODEOWNERS path exists; `MUST_BE_OWNED` paths have an owner.
- `repos.yaml` lists exactly the Gradle modules in `settings.gradle.kts`.

## Data & API Changes

- Contract: none.
- DB: none.
- Config: none.

## Open Questions

- [x] D-3 (thin CLAUDE.md pointer) and D-6 (change archives may use the requester's language) approved by the owner
  in the 2026-12-21 session instruction to execute the plan to completion.

## HARD-GATE Confirmations

- [x] Contract-sync rule checked (no API change).
- [x] No deleted-API resurrection.
- [x] Verification matrix planned: `AgentAssetsConsistencyTest` + `checkstyleTest`.

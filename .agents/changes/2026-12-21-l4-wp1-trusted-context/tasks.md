# Tasks: WP-1 trusted context — loadable AI assets, accurate standards, owned gates

| # | Task | Files (exact paths + signatures) | Verify | Status |
|---|------|----------------------------------|--------|--------|
| T1.1 | Add `AgentAssetsConsistencyTest` (G-06/G-09 regression guard) | `archforge-server-admin/src/test/java/com/lesofn/archforge/server/admin/config/AgentAssetsConsistencyTest.java`; `archforge-server-admin/build.gradle.kts` test inputs | `./gradlew :archforge-server-admin:compileTestJava :archforge-server-admin:checkstyleTest` | done |
| T1.2 | Make skills/personas loadable and links resolve (G-06) | `.agents/skills/*/SKILL.md`, `.agents/skills/index.yaml`, `.agents/agents/*.md`, `docs/specs/directory.md` | `AgentAssetsConsistencyTest` | done |
| T1.3 | CODEOWNERS covers AI assets and gates (G-09) | `.github/CODEOWNERS` | `AgentAssetsConsistencyTest` | done |
| T1.4 | Bring canonical standard and docs in line with reality (G-07) | `.agents/skills/archforge-project-standard/standard.md`, `CLAUDE.md`, `docs/specs/security.md`, `README.md`, `README.zh-CN.md` | `AgentAssetsConsistencyTest` | done |
| T1.5 | Deduplicate AGENTS.md/CLAUDE.md; align memory/rules (G-08/G-10) | `docs/breaking-changes.md`, `AGENTS.md`, `CLAUDE.md`, `.github/pull_request_template.md`, `CONTRIBUTING.md`, `.agents/memory/*` | `AgentAssetsConsistencyTest` | done |

Status values: `pending` / `in_progress` / `done` / `blocked(<reason>)`

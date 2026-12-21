# Execution Log: WP-1 trusted context — loadable AI assets, accurate standards, owned gates

## 2026-12-21 — round 1

**Changed**:
- Added `AgentAssetsConsistencyTest` (6 tests: skill dirs/frontmatter, reviewer personas, skill index targets,
  relative links, CODEOWNERS coverage, `repos.yaml` vs Gradle modules) and declared its inputs in
  `archforge-server-admin/build.gradle.kts`.
- Converted `.agents/skills/{backend-api-design,cross-module-change,frontend-page-dev}.md` to
  `<name>/SKILL.md` with frontmatter; rewrote link targets; added `archforge-project-standard` frontmatter; removed
  obsolete `install.sh` and `README.md`; updated `index.yaml`.
- Added frontmatter to both reviewer personas; updated `docs/specs/directory.md`.
- Replaced `.github/CODEOWNERS` (covers `.agents/`, `AGENTS.md`, `CLAUDE.md`, `config/`, `.github/`,
  `build.gradle.kts`, `settings.gradle.kts`, `gradle/`, BOM, archunit store and architecture test dirs; explicitly
  un-owns `.agents/changes/`).
- Corrected 13 places in `standard.md`, 2 in `CLAUDE.md`, 1 in `docs/specs/security.md`, 3 in READMEs.
- Moved breaking changes to `docs/breaking-changes.md`; `AGENTS.md` now links there and carries Build Commands +
  Code Style; `CLAUDE.md` is a `@AGENTS.md` pointer; PR template and CONTRIBUTING updated; memory updated.

**Commands**:
```
$ ./gradlew :archforge-server-admin:compileTestJava :archforge-server-admin:checkstyleTest --console=plain
BUILD SUCCESSFUL in 25s

$ ./gradlew :archforge-server-admin:test --tests '*AgentAssetsConsistencyTest*' -PexcludeTags=slow --console=plain
AgentAssetsConsistencyTest > skillIndexPointsAtExistingFiles() FAILED
AgentAssetsConsistencyTest > everySkillIsADirectoryWithANamedAndDescribedSkillFile() FAILED
AgentAssetsConsistencyTest > codeownersPathsExistAndCoverGateConfiguration() FAILED
AgentAssetsConsistencyTest > relativeMarkdownLinksResolve() FAILED
AgentAssetsConsistencyTest > reviewerPersonasCarryNameAndDescription() FAILED
6 tests completed, 5 failed
BUILD FAILED

# after T1.2/T1.3/T1.4/T1.5
$ ./gradlew :archforge-server-admin:test --tests '*AgentAssetsConsistencyTest*' -PexcludeTags=slow --console=plain
BUILD SUCCESSFUL in 7s
```
**Findings**: `standard.md` still mentions `BusinessException` only in the new sentence stating there is no shared
`BusinessException`; the old `throw new BusinessException` is gone. The Skill `standard.md` now has headings
5.4–5.7 each exactly once.
**Warnings**: pre-existing Checkstyle warning in `MetaTableDdlMatrixIntegrationTest.java` (unrelated, non-blocking).
**Skipped**: T1.2 Step 10 (opening a new Devin session to visually confirm skill discovery) cannot be done from a
non-interactive session; the contract test verifies frontmatter/name/description/index mechanically.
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

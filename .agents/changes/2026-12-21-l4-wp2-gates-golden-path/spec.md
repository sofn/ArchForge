# Spec: WP-2 gates and golden path

Date: 2026-12-21 · Status: done · Tier: T2

## Background & Goals

Close G-02, G-04, G-05, G-12, G-13, G-14, G-19 (CI part) of the L4 assessment: change-level CI gates must fail in
push and PR flows, prose rules must become gates, and L4 business modules need one reference shape.

## Current State (verified)

- `.github/workflows/ci.yml`: `Diff coverage gate` and the PR comment were `if: github.event_name == 'pull_request'`;
  `oasdiff breaking` had no `--fail-on`; contract base on push fell back to `origin/main`; `oasdiff` installed via
  `curl … | sh`, `diff-cover` unpinned.
- `archforge-module-task` named its repository `internal/repository/TaskDao`; `ArchitectureTest` ARCH-005/008/015
  enumerated package names (`task` missing from ARCH-005/008); `ModulithIntegrationTest` hard-coded the module set.
- `var` used 5 times in tests; `@Autowired` field in `ServerController.serverMonitorService`; no `cn.hutool` guard.
- Coverage floors only move up by rule; no helper to measure line coverage for the archive step.

## Scope

### In
- ADR-0015 + CI changes: unified comparison base (PR target / push `before`), diff-coverage gate on both events,
  `oasdiff breaking --fail-on ERR --err-ignore spec/breaking-changes-accepted.md`, gate self-test, pinned
  `oasdiff` 1.42.0 (checksum-verified) and `diff-cover` 12.0.0.
- ADR-0016 + task module alignment (`TaskRepository` in `internal.dao`) + docs updates.
- ArchUnit ARCH-015/005/008 driven by `@ApplicationModule` set; `ModuleWiringConsistencyTest`.
- Checkstyle `MatchXpath` bans `var`; Gradle resolution guard bans `cn.hutool`; ARCH-016 bans `@Autowired` fields;
  fix the 5 `var` uses and `ServerController`.
- `scripts/coverage-ratio.py` + archive-command coverage ratchet step.

### Out
- Gradle dependency verification metadata, repository mirror ordering, Dependabot/secret scanning (owner actions
  A-2/A-3), `ModuleWiringConsistencyTest` covers module wiring only.

## Business Rules

- Any breaking contract change must be either avoided or listed in `spec/breaking-changes-accepted.md` (CODEOWNERS
  owned); the oasdiff gate fails CI otherwise.
- Every Spring Data repository is named `*Repository` and lives in `internal.dao`; modules follow ADR-0016.
- No `var`, no `cn.hutool`, no `@Autowired` fields.
- Coverage floors never ratchet down; archive step increases a floor only from a full-suite measurement.

## Data & API Changes

- Contract: none (`spec/openapi.yaml` untouched).
- DB: none.
- Config: none.

## Open Questions

- [x] D-1 (L4 module shape) approved as option A by the owner in the 2026-12-21 session instruction.
- [x] HARD-GATE ADR-0015 and ADR-0016 approved by the owner in the 2026-12-21 session instruction ("complete the
  plans and verify").

## HARD-GATE Confirmations

- [x] Contract-sync rule checked (no API change).
- [x] No deleted-API resurrection.
- [x] Verification matrix planned: targeted tests + full Docker-less verify; CI negative run on PR.

## Risks

- CI YAML changes cannot be fully executed locally; validated with `js-yaml`, local `oasdiff 1.42.0` self-test, and
  PR CI. Rollback is a single revert of the CI/ADR commit.

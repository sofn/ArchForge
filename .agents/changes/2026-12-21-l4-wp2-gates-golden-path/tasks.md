# Tasks: WP-2 gates and golden path

| # | Task | Files (exact paths + signatures) | Verify | Status |
|---|------|----------------------------------|--------|--------|
| T2.1 | CI change-level gates hold on push and PR (G-02) | `docs/adr/0015-*.md`, `docs/adr/README.md`, `scripts/fixtures/oasdiff/{base,breaking}.yaml`, `spec/breaking-changes-accepted.md`, `.github/workflows/ci.yml` | YAML parse + local oasdiff self-test + PR CI | done |
| T2.2 | Pin and verify CI tools (G-19) | `.github/workflows/ci.yml` (`OASDIFF_VERSION=1.42.0`, `DIFF_COVER_VERSION=12.0.0`, checksum verify) | YAML parse + release asset/checksum check | done |
| T2.4 | ADR-0016 + task module reference shape (G-12) | `docs/adr/0016-*.md`, `docs/specs/{module-governance,naming}.md`, `archforge-module-task/**` (`TaskRepository` in `internal.dao`) | `./gradlew :archforge-module-task:test` | done |
| T2.3 | ArchUnit rules follow `@ApplicationModule`; wiring test (G-13/G-14) | `ArchitectureTest` (`domainModuleRoots`, ARCH-005/008/015), `ModuleWiringConsistencyTest` | targeted tests + negative probes | done |
| T2.5 | Gate three prose rules (G-05) | `config/checkstyle/checkstyle.xml`, root `build.gradle.kts`, `ArchitectureTest.noFieldInjection`, `ServerController`, 3 test files, `AGENTS.md` | checkstyle + targeted tests | done |
| T2.6 | Coverage ratchet helper (G-04) | `scripts/coverage-ratio.py`, `.agents/commands/archive.md` | `--self-test` + task module ratio `0.79` | done |

Status values: `pending` / `in_progress` / `done` / `blocked(<reason>)`

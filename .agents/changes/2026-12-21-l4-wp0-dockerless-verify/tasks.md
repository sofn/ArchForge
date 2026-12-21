# Tasks: WP-0 baseline fix — Docker-less verify green

| # | Task | Files (exact paths + signatures) | Verify | Status |
|---|------|----------------------------------|--------|--------|
| T0.1 | Docker-less verify green (G-01) | `build.gradle.kts` (`checkSlowTags`, coverage `onlyIf`, `verify` banner); `AdminApiIntegrationTest.groovy` `@Tag("slow")`; `docs/adr/0014-*.md`; `docs/adr/README.md`; `AGENTS.md`; `.agents/memory/pitfalls/build.md` | `./gradlew verify -PexcludeTags=slow --console=plain` | done |

Status values: `pending` / `in_progress` / `done` / `blocked(<reason>)`

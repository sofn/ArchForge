# Tasks: WP-5 autonomy loop

| # | Task | Files (exact paths + signatures) | Verify | Status |
|---|------|----------------------------------|--------|--------|
| T5.1 | Autonomy tiers from CODEOWNERS (G-20) | `scripts/change-tier.py`, `.github/CODEOWNERS`, `AGENTS.md`, `.agents/commands/{propose,apply}.md`, `.agents/changes/_templates/spec.md`, `CONTRIBUTING.md` | `change-tier.py --self-test` + `--paths` checks | done |
| T5.2 | Independent review record gate (G-11) | `.agents/changes/_templates/review.md`, `.agents/commands/{review,archive}.md`, `.agents/changes/README.md`, `AgentAssetsConsistencyTest.doneChangesCarryAnApprovedReview`, `archforge-server-admin/build.gradle.kts` inputs, `review.md` in each archive | `AgentAssetsConsistencyTest` (7 tests) | done |
| T5.3 | Change trailer and workflow metrics (G-20/G-28) | `scripts/ai-metrics.py`, `AGENTS.md`, `.agents/commands/{apply,archive}.md`, `.agents/memory/preferences.md` | `ai-metrics.py --self-test` + real run | done |

Status values: `pending` / `in_progress` / `done` / `blocked(<reason>)`

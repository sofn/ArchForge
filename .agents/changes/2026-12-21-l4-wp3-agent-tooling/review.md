# Review: WP-3 agent tooling

## 2026-12-21 — round 1

Reviewer: spec-reviewer — separate read-only Explore session (did not write the change)
Scope: `git diff origin/main...feature/l4-ai-native` (branch, 22 commits at review time)

| Severity | Finding | Evidence |
|---|---|---|
| blocker | This archive is marked `Status: done` but has no `review.md`; the WP-5 gate requires a last `Verdict: approve`. Resolved when this file is added. | `.agents/changes/2026-12-21-l4-wp3-agent-tooling/spec.md:3`; `AgentAssetsConsistencyTest.java:39,180-205` |

Checked independently: spec coverage, contract sync (`spec/openapi.yaml` untouched), security rules, naming, tests against spec; `change-tier.py --self-test` and `ai-metrics.py --self-test` pass; the WP-3 agent tooling implementation was read in source, not taken from the log.

Verdict: changes-required

## 2026-12-21 — round 2

Reviewer: spec-reviewer (re-review) + code-quality-reviewer (findings addressed)
Checked independently: blocker resolved (review.md present); code-quality should-fix addressed: MetaCommand.Generate catches IllegalArgumentException and returns 2; McpServerMode codegen_plan schema requires table; SkillInstaller restricts index.yaml exclusion to skills and documents legacy codex/devin cleanup. CLI tests/static checks PASS.

Verdict: approve

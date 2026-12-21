# Execution Log: WP-5 autonomy loop

## 2026-12-21 — round 1

**Changed**:
- `scripts/change-tier.py` + CODEOWNERS additions for migrations/docker/scripts/auth/security.
- `AGENTS.md`: Autonomy Tiers section, classify-before-proceed workflow, `Change:` trailer rule.
- `.agents/commands/propose.md`, `apply.md`, `review.md`, `archive.md`; `.agents/changes/_templates/spec.md` Tier
  header and new `review.md` template; `.agents/changes/README.md`.
- `AgentAssetsConsistencyTest.doneChangesCarryAnApprovedReview` with `REVIEW_REQUIRED_SINCE = 2026-12-21`; admin
  test inputs include change archive specs/reviews.
- `scripts/ai-metrics.py`; `.agents/memory/preferences.md`; `CONTRIBUTING.md`.

**Commands**:
```
$ python3 scripts/change-tier.py --self-test
self-test ok
$ python3 scripts/change-tier.py --paths README.md archforge-module-task/src/main/java/.../TaskService.java
T1
$ python3 scripts/change-tier.py --paths archforge-module-cms/src/main/resources/db/migration/cms/V3__x.sql AGENTS.md
T2
T2  AGENTS.md  (CODEOWNERS: /AGENTS.md)
T2  archforge-module-cms/src/main/resources/db/migration/cms/V3__x.sql  (CODEOWNERS: **/db/migration/)
$ python3 scripts/change-tier.py | head -1
T2
$ python3 scripts/ai-metrics.py --self-test
self-test ok
$ python3 scripts/ai-metrics.py --since "2026-12-01"
| Commits | 127 |
| Fix share | 57/127 (44%) |
| Reverts | 0 |
| Traced commits | 0/127 (0%) |
| Commits per change | n/a |
| Changes done | 14 |
| Reviewed changes | 0/14 |
| Tier mix | T2: 4, unset: 10 |
```
**Findings**: the tier script reads the real CODEOWNERS and reports T2 for this WP (it touches `AGENTS.md`,
`.agents/` and `.github/CODEOWNERS`). Baseline before this change: 0/14 done archives had a review record and 0
commits carried a trailer.
**Warnings**: none.
**Skipped**: branch protection / auto-merge (owner action A-1) is outside the repository.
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

## 2026-12-21 — final verification

**Commands**:
```
$ ./gradlew verify --console=plain
| ARCHFORGE VERIFY
| [PASS] compile + spotless
| [PASS] checkstyle + errorprone/nullaway + spotbugs
| [PASS] forbiddenapis (incl. test-skip annotation ban)
| [PASS] unit + integration tests
| [PASS] archunit contract
| [PASS] coverage floors
| Result: PASS
BUILD SUCCESSFUL in 2m 30s

$ ./archforge verify --docker-less --json
{"result":"PASS","dockerLess":true,"failedTasks":[],"failedTests":[],"coverageViolations":[],"log":".../build/verify.log"}

$ ./gradlew generateOpenApi   # spec/openapi.yaml 0 diff
BUILD SUCCESSFUL

$ ./gradlew :archforge-server-admin:test --tests '*AgentAssetsConsistencyTest*' -PexcludeTags=slow
BUILD SUCCESSFUL (7 tests)

$ python3 scripts/change-tier.py --self-test && python3 scripts/ai-metrics.py --self-test
self-test ok / self-test ok
```
**Findings**: full suite (Docker/Testcontainers + coverage floors) and Docker-less inner loop are both green
after the review fixes; `spec/openapi.yaml` regenerated with zero diff.
**Skipped**: `archforge-server-admin:bootRun` live smoke not repeated here (same app context is exercised by the
integration tests and CI startup-smoke job).
**Services**: none.

# Spec: WP-5 autonomy loop

Date: 2026-12-21 · Status: done · Tier: T2

## Background & Goals

Close G-11, G-20, G-28 of the L4 assessment: the human approval boundary becomes mechanical (CODEOWNERS →
T0/T1/T2), every done change carries an independent review record, commits carry change provenance, and one command
reports workflow metrics.

## Current State (verified)

- `AGENTS.md` demanded user approval for every change; `propose` stopped unconditionally; no tier classification.
- 14 change archives existed; 0 had a review record; `review` had no output template or verdict convention.
- Commits had no provenance trailer; no script computed fix share, trace coverage or tier mix.
- `.github/CODEOWNERS` did not own schema migrations, deployment, scripts, auth or security code.

## Scope

### In
- `scripts/change-tier.py` (CODEOWNERS → T0/T1/T2), CODEOWNERS additions, `AGENTS.md` Autonomy Tiers and workflow
  item 2, `propose`/`apply` updates, spec template `Tier:` header, `CONTRIBUTING.md` note.
- `_templates/review.md`, rewritten `review` command, `archive.md` gate, changes README row,
  `AgentAssetsConsistencyTest.doneChangesCarryAnApprovedReview` with `REVIEW_REQUIRED_SINCE = 2026-12-21`.
- `scripts/ai-metrics.py`, `Change:` commit trailer rule in `AGENTS.md`/`apply.md`/`preferences.md`, archive metrics
  snapshot step.

### Out
- No external-LLM CI review step; branch protection / auto-merge (A-1) remains an owner action.

## Business Rules

- Tier comes from `scripts/change-tier.py` only; T2 paths (CODEOWNERS-owned) require owner approval before code and
  before merge. `.agents/changes/` stays unowned so archives are agent work product.
- A change archive dated on or after 2026-12-21 with `Status: done` must have a `review.md` whose last `Verdict:`
  line is `approve`.
- Every commit of a change created after this rule lands carries `Change: .agents/changes/<dir>` as its last
  line; `Co-Authored-By` stays banned. (Earlier commits on this branch were made before the rule existed.)

## Data & API Changes

- Contract: none (`spec/openapi.yaml` untouched).
- DB: none.

## Open Questions

- [x] D-2 (never push to `main`, work on branch + PR) and D-7 (`Change:` trailer) approved by the owner in the
  2026-12-21 session instruction ("新建分支并创建PR", execute the plans to completion).
- [x] HARD-GATE governance rule change in `AGENTS.md` approved by the same instruction.

## HARD-GATE Confirmations

- [x] Contract-sync rule checked (no API change).
- [x] No deleted-API resurrection.
- [x] Verification matrix planned: script self-tests, `AgentAssetsConsistencyTest` (7 tests), full verify.

## Risks

- Until branch protection requires code-owner review on `main` (owner action A-1), every merge remains the owner's;
  `AGENTS.md` states this explicitly.

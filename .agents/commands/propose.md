# propose — turn a requirement into a change spec

Input: a requirement, bug report, or idea.

1. Read `repos.yaml`, `AGENTS.md`, relevant `docs/specs/*` and `.agents/memory/pitfalls.md` first.
2. Investigate the codebase: every current-state claim must cite `path + Class.method`. No guessing.
3. Create `../codeplans/ArchForge/changes/<date>-<topic>/` from `_templates/`: fill `spec.md` and `tasks.md`.
4. Classify: `python3 scripts/change-tier.py --paths <every file tasks.md names>`. Write the tier and the paths that
   decided it into `spec.md` (Tier line in the header).
5. **T2**: resolve open questions with the user, then STOP — no implementation code until the owner approves the
   spec (the HARD-GATE list must be fully checked). **T0 / T1**: resolve open questions that block the work, then
   continue with `apply`; do not wait.

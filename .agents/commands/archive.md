# archive — close out a completed change

1. Confirm `tasks.md` all done, `execution-log.md` shows green verification, and the last `Verdict:` in `review.md`
   is `approve`.
2. Ratchet coverage — floors only move up. For every module whose `src/main` this change touched, with the **full**
   suite (Docker, or the CI run's `jacoco-aggregate-report` artifact):
   `./gradlew :<module>:test :<module>:jacocoTestReport && python3 scripts/coverage-ratio.py <module-dir>`.
   When the result exceeds the module's entry in `coverageFloors` (root `build.gradle.kts`) by more than 0.03, set
   the floor to the measured value minus 0.02 and record both numbers in `execution-log.md`. Without the full suite,
   write "coverage ratchet: not run (no Docker)" — never ratchet from a filtered run.
3. Fold durable learnings outward:
   - recurring mistakes → `.agents/memory/pitfalls/<topic>.md` (+ index entry)
   - lasting conventions → `.agents/skills/` or `docs/specs/`
   - architectural decisions → `docs/adr/` (create ADR if none exists)
4. Mark the change `status: done` in its spec.md header.
5. The change dir stays in `../codeplans/ArchForge/changes/` as the permanent archive — do not delete.
6. Append the output of `python3 scripts/ai-metrics.py` to `execution-log.md` under a `## Metrics at archive`
   heading. A fix share that keeps rising, or reviewed changes below done changes, is a finding: write the cause
   into `.agents/memory/pitfalls/` or turn it into a gate.

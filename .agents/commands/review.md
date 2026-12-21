# review — independent review of an implemented change

The reviewer must not be the session that wrote the change. Start a **separate agent** with the
`spec-reviewer` persona (does the change match its spec?) and, for T1/T2 changes, a second one with
`code-quality-reviewer` (what do the gates not catch?). Give each only: the change directory, the base ref, and the
head ref. They are read-only.

- The reviewer verifies claims by reading code and re-running commands — never by trusting `execution-log.md`.
- Check: spec coverage, contract sync (`spec/openapi.yaml` regenerated, not edited), security rules, naming, tests
  against `test-spec.md`, and that the change's tier (`scripts/change-tier.py`) matches `spec.md`.
- Output goes into `../codeplans/ArchForge/changes/<name>/review.md` (template: `_templates/review.md`): a findings table with
  severity and `file:line`, what was checked independently, and one `Verdict:` line.
- `changes-required`: back to `apply`, fix, then review again — append a new round, never rewrite an old one.
- A change is done only when the last `Verdict:` is `approve`; the archive checklist checks it.

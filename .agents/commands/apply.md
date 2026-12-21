# apply — execute an approved change spec

Precondition: `../codeplans/ArchForge/changes/<name>/spec.md` is approved. If reality diverges from spec, update spec first (Spec is Truth).

Per task in `tasks.md` order:
1. Implement exactly the listed files/signatures — no scope creep.
2. Verify per the per-edit protocol in `AGENTS.md` (`compileJava` + `checkstyleMain` minimum).
3. Append a block to `execution-log.md`: commands, real output, findings, skips.
4. Update task status in `tasks.md`.
5. Commit with the trailer `Change: ../codeplans/ArchForge/changes/<name>` (last line of the message).

Before opening the pull request run `python3 scripts/change-tier.py` (no arguments). If it now prints a higher tier
than `spec.md` records, the change grew into an owned path: stop and ask.

Never claim "passed" without evidence in execution-log. Never batch unverified edits.

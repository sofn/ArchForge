# Review: <topic>

Append-only. One section per review round; the last `Verdict:` line is the one that counts.

## <YYYY-MM-DD> — round 1

Reviewer: <spec-reviewer | code-quality-reviewer> — a separate agent session that did not write the change
Scope: `git diff <base>...<head>` (<n> files)

| Severity | Finding | Evidence |
|---|---|---|
| blocker / should-fix / nit | <what is wrong and what to do instead> | `path/File.java:123` |

Checked independently: <HARD-GATE items, contract sync, tests re-run — with the command and its result>

Verdict: <approve | changes-required>

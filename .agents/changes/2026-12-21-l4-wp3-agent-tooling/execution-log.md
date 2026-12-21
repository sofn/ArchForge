# Execution Log: WP-3 agent tooling

## 2026-12-21 — round 1

**Changed**:
- `archforge`: JDK resolution through JAVA_HOME/PATH/java_home, rebuild output to stderr.
- `VerifyCommand.java` + `VerifyCommandTest.java`, `ArchForgeCli` registration/footer, `AGENTS.md` note.
- `McpServerMode.java` / `McpServerModeTest.java` rewritten: `Tool` records with descriptions/schemas, `CliInvoker`,
  `tools/call`, `-32602` unknown tool, read-only/verification tools only; `.mcp.json`.
- `SkillInstaller.java` manifest-based mirror to `.claude/`, cursor rule, no-op for devin/codex; `SkillsCommand`
  messages; `.gitignore`; docs `archforge-cli/README.md`, `CLAUDE.md`, ArchForgeDocs EN/ZH CLI & AI workflow pages.

**Commands**:
```
$ bash -n archforge
syntax ok
$ ./archforge --version > /tmp/out 2> /tmp/err
exit=0; stdout: archforge-cli 0.1.0-SNAPSHOT   (rebuild lines only in stderr)
$ env -u JAVA_HOME PATH=/usr/lib/jvm/java-21-openjdk-amd64/bin:/usr/bin:/bin ./archforge --version
ERROR: ArchForge requires JDK 25+ — none found via JAVA_HOME, PATH or /usr/libexec/java_home.
exit=1

$ ./gradlew :archforge-cli:compileJava :archforge-cli:compileTestJava :archforge-cli:checkstyleMain \
            :archforge-cli:checkstyleTest :archforge-cli:spotbugsMain :archforge-cli:test
BUILD SUCCESSFUL in 23s

$ ./archforge skills install claude
Installed 12 file(s) for claude → .claude/{skills,agents,commands}/ (mirror of .agents/)
# counts: skills dirs 4, agents 2, commands 5
$ ./archforge skills install devin
devin reads AGENTS.md and .agents/ natively — nothing to install.
$ ./archforge skills remove claude   # .claude empty afterwards; git status clean

$ printf ... | ./archforge mcp 2>/dev/null | python3 -c "..."
1 isError=None  (initialize)
2 isError=False # Machine-readable ArchForge project map. | # Sibling clones, ...
3 isError=False   [ OK ] java 25 (need >= 25) |   [ OK ] docker daemon 26.1.5+ ...

$ ./archforge verify --docker-less --json
# first run caught :archforge-cli:spotlessJavaCheck FAIL (summary JSON result FAIL)
$ ./gradlew spotlessApply
$ ./archforge verify --docker-less --json
{"result":"PASS","dockerLess":true,"failedTasks":[],"failedTests":[],"coverageViolations":[],"log":".../build/verify.log"}
exit=0
```
**Findings**: the wrapper redirects both the rebuild notice and Gradle output to stderr; `verify --json` last line
is one JSON object; `skills install claude` mirrors 12 files; `archforge mcp` stdout contains only JSON-RPC lines.
ArchForgeDocs commit `2f28557` on branch `feature/l4-ai-native`.
**Warnings**: Gradle/Lombok JVM warnings only; non-blocking.
**Skipped**: `archforge.bat` not changed (out of scope); `skills remove claude` message says "block" (behaviour is
manifest mirror removal; cosmetic, not changed).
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

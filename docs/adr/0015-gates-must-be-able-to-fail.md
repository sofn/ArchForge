# 0015. A gate must be able to fail, and a written rule must be a gate

Date: 2026-12-21
Status: accepted

## Context

Two change-level CI gates did not hold in the flow the repository actually uses. The diff-coverage gate ran on
`pull_request` events only, while almost every change reached `main` by direct push (8 merges in 625 commits). The
contract gate ran `oasdiff breaking` without `--fail-on`, which reports breaking changes and exits 0; on a push it
also compared `origin/main` with the commit just pushed to it. Separately, three rules existed only as prose in
`AGENTS.md` / `CLAUDE.md`: no `var`, no hutool, no field injection.

## Decision

- Change-level gates compare against "main before this change": the target branch on a pull request, the pushed
  ref's previous commit (`github.event.before`) on a push. They run on both events.
- `oasdiff breaking` runs with `--fail-on ERR`. An intended breaking change is listed in
  `spec/breaking-changes-accepted.md` (`--err-ignore`), which is owned through CODEOWNERS.
- Every CI gate that wraps an external tool has a self-test step that feeds it a known violation and fails the job
  when the tool does not fail.
- Tools installed in CI are pinned to a released version and verified (checksum or exact version).
- The three prose rules become gates: a Checkstyle XPath check bans `var`, a Gradle resolution guard bans
  `cn.hutool`, an ArchUnit rule (ARCH-016) bans `@Autowired` fields.

## Consequences

- A direct push that lowers new-code coverage below 60 % or breaks the contract turns `main` red.
- Making a breaking change on purpose is one reviewed line in `spec/breaking-changes-accepted.md`.
- The five existing `var` uses in tests and the one `@Autowired` field are fixed in the same change.

## Alternatives considered

- Rely on branch protection alone (pull requests only): the contract gate would still be unable to fail.
- Keep the prose rules: an agent follows the nearest example, and the examples were not all compliant.

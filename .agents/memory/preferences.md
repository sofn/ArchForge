# Preferences — how this project's owner likes work done

- Plan first, execute after approval (`AGENTS.md` workflow). Non-trivial work gets a `../codeplans/ArchForge/changes/` dir.
- Evidence over claims: report real commands + trimmed output, not "should work".
- Commits: no `Co-Authored-By` lines. English commit messages, conventional style, trailer
  `Change: ../codeplans/ArchForge/changes/<dir>` on every commit of a change.
- AI-facing files (AGENTS.md, `.agents/skills|agents|commands|memory|knowledge`): **English only**. A change archive
  (`../codeplans/ArchForge/changes/<name>/`) may be written in the requester's language.
- Cross-repo work: touch other repos only when explicitly required; state it in the plan.

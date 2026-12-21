#!/usr/bin/env python3
"""Print the autonomy tier of a change (AGENTS.md → Autonomy Tiers).

    python3 scripts/change-tier.py                      # this branch against origin/main, plus uncommitted files
    python3 scripts/change-tier.py --base main
    python3 scripts/change-tier.py --paths a/B.java docs/adr/0001.md      # planned files, before any diff exists
    python3 scripts/change-tier.py --self-test

T2: a path with a code owner (.github/CODEOWNERS) — the owner approves the plan and reviews the pull request.
T1: production code or a build file, no owned path.   T0: everything else.
"""

import subprocess
import sys
from pathlib import Path


def parse_codeowners(text: str) -> list[tuple[str, bool]]:
    """(pattern, has_owner) in file order. A pattern line without owners un-owns what it matches."""
    rules = []
    for line in text.splitlines():
        line = line.split("#", 1)[0].strip()
        if not line:
            continue
        parts = line.split()
        rules.append((parts[0], len(parts) > 1))
    return rules


def matches(pattern: str, path: str) -> bool:
    if pattern.startswith("**/"):                       # **/dir/ — that directory at any depth
        return "/" + pattern[3:] in "/" + path
    if pattern.endswith("/"):                           # /dir/ — directory prefix
        return path.startswith(pattern.lstrip("/"))
    return path == pattern.lstrip("/")                  # /file — exactly that file


def owning_pattern(rules: list[tuple[str, bool]], path: str) -> str | None:
    owner = None
    for pattern, has_owner in rules:                    # the last matching pattern wins
        if matches(pattern, path):
            owner = pattern if has_owner else None
    return owner


def classify(rules: list[tuple[str, bool]], paths: list[str]) -> tuple[str, list[str]]:
    owned, production = [], []
    for path in sorted(set(paths)):
        pattern = owning_pattern(rules, path)
        if pattern:
            owned.append(f"T2  {path}  (CODEOWNERS: {pattern})")
        elif "/src/main/" in "/" + path or path.endswith(".gradle.kts"):
            production.append(f"T1  {path}")
    if owned:
        return "T2", owned
    if production:
        return "T1", production
    return "T0", []


def changed_paths(base: str) -> list[str]:
    def git(*args: str) -> list[str]:
        result = subprocess.run(["git", *args], capture_output=True, text=True, check=False)
        if result.returncode != 0:
            raise SystemExit(f"git {' '.join(args)} failed: {result.stderr.strip()}")
        return [line for line in result.stdout.splitlines() if line]
    return git("diff", "--name-only", f"{base}...HEAD") + git("diff", "--name-only", "HEAD") \
        + git("ls-files", "--others", "--exclude-standard")


def self_test() -> None:
    rules = parse_codeowners("""
        /spec/            @o
        /.agents/         @o
        /.agents/changes/
        /build.gradle.kts @o
        **/db/migration/  @o
    """)
    assert classify(rules, ["README.md", ".agents/changes/2027-01-01-x/spec.md"])[0] == "T0"
    assert classify(rules, ["archforge-module-task/src/test/java/A.java"])[0] == "T0"
    assert classify(rules, ["archforge-module-task/src/main/java/A.java"])[0] == "T1"
    assert classify(rules, ["archforge-module-task/build.gradle.kts"])[0] == "T1"
    assert classify(rules, ["build.gradle.kts"])[0] == "T2"
    assert classify(rules, [".agents/skills/x/SKILL.md"])[0] == "T2"
    assert classify(rules, ["archforge-module-x/src/main/resources/db/migration/x/V1__t.sql"])[0] == "T2"
    tier, why = classify(rules, ["spec/openapi.yaml", "archforge-module-task/src/main/java/A.java"])
    assert tier == "T2" and why == ["T2  spec/openapi.yaml  (CODEOWNERS: /spec/)"], "T2 lists only the owned paths"
    print("self-test ok")


def main() -> int:
    args = sys.argv[1:]
    if args == ["--self-test"]:
        self_test()
        return 0
    base = "origin/main"
    if "--base" in args:
        base = args[args.index("--base") + 1]
    paths = args[args.index("--paths") + 1:] if "--paths" in args else changed_paths(base)
    rules = parse_codeowners(Path(".github/CODEOWNERS").read_text(encoding="utf-8"))
    tier, why = classify(rules, paths)
    print(tier)
    print("\n".join(why))
    return 0


if __name__ == "__main__":
    sys.exit(main())

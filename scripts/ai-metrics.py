#!/usr/bin/env python3
"""How the agent workflow is doing, from git history and the change archives.

    python3 scripts/ai-metrics.py                       # last 30 days
    python3 scripts/ai-metrics.py --since "2026-12-01"
    python3 scripts/ai-metrics.py --self-test

Fix share is a rough proxy for rework: commits that repair something an earlier commit got wrong.
"""

import datetime
import json
import re
import statistics
import subprocess
import sys
from pathlib import Path

TRAILER = re.compile(r"^Change:\s*(\S+)\s*$", re.M)
VERDICT = re.compile(r"^Verdict:\s*(\S+)", re.M)
TIER = re.compile(r"Tier:\s*(T[012])")
DONE = re.compile(r"Status:\s*done", re.I)


def benchmark_metrics(runs: list[dict]) -> dict[str, str]:
    """Summarize completed measured runs without inferring unmeasured human edits."""
    complete = [run for run in runs if "finished_at" in run and "first_gate" in run]
    count = len(complete)
    passed = sum(run["first_gate"]["exit_code"] == 0 for run in complete)
    edits = [run["human_modified_lines"] for run in complete if run.get("human_modified_lines") is not None]
    elapsed = [run["elapsed_seconds"] for run in complete]
    return {
        "Benchmark runs": str(count),
        "First gate pass": f"{passed}/{count}",
        "Human modified lines (median)": str(statistics.median(edits)) if edits else "unmeasured",
        "Human edit measurements": f"{len(edits)}/{count}",
        "Benchmark seconds (median)": str(round(statistics.median(elapsed), 3)) if elapsed else "n/a",
    }


def read_benchmarks(since: datetime.date) -> list[dict]:
    runs = []
    for path in sorted(Path("../codeplans/ArchForge/changes").glob("*/benchmarks/*/result.json")):
        try:
            date = datetime.date.fromisoformat(path.parents[2].name[:10])
        except ValueError:
            continue
        if date >= since:
            runs.append(json.loads(path.read_text()))
    return runs


def commit_metrics(commits: list[tuple[str, str]]) -> dict[str, str]:
    """commits: (subject, body) of the non-merge commits in the window."""
    total = len(commits)
    per_change: dict[str, int] = {}
    for _, body in commits:
        for change in TRAILER.findall(body):
            per_change[change] = per_change.get(change, 0) + 1
    traced = sum(1 for _, body in commits if TRAILER.search(body))
    fixes = sum(1 for subject, _ in commits if subject.startswith("fix"))
    share = (lambda n: f"{n}/{total} ({100 * n // total}%)" if total else "0/0")
    return {
        "Commits": str(total),
        "Fix share": share(fixes),
        "Reverts": str(sum(1 for subject, _ in commits if subject.startswith("Revert"))),
        "Traced commits": share(traced),
        "Commits per change": str(statistics.median(per_change.values())) if per_change else "n/a",
    }


def change_metrics(changes: list[tuple[str, str]]) -> dict[str, str]:
    """changes: (spec.md text, review.md text or '') of the archives dated in the window."""
    done = [(spec, review) for spec, review in changes if DONE.search(spec)]
    reviewed = sum(1 for _, review in done if (VERDICT.findall(review) or [""])[-1] == "approve")
    tiers: dict[str, int] = {}
    for spec, _ in done:
        found = TIER.search(spec)
        key = found.group(1) if found else "unset"
        tiers[key] = tiers.get(key, 0) + 1
    return {
        "Changes done": str(len(done)),
        "Reviewed changes": f"{reviewed}/{len(done)}",
        "Tier mix": ", ".join(f"{tier}: {count}" for tier, count in sorted(tiers.items())) or "n/a",
    }


def read_commits(since: str) -> list[tuple[str, str]]:
    out = subprocess.run(["git", "log", "--no-merges", f"--since={since}", "--pretty=%s%x1f%b%x1e"],
                         capture_output=True, text=True, check=True).stdout
    commits = []
    for record in out.split("\x1e"):
        if record.strip():
            subject, _, body = record.strip("\n").partition("\x1f")
            commits.append((subject, body))
    return commits


def read_changes(since: datetime.date) -> list[tuple[str, str]]:
    changes = []
    roots = [Path("../codeplans/ArchForge/changes")]
    for root in roots:
        if not root.is_dir():
            continue
        for directory in sorted(root.iterdir()):
            if not directory.is_dir():
                continue
            try:
                dated = datetime.date.fromisoformat(directory.name[:10])
            except ValueError:
                continue
            spec, review = directory / "spec.md", directory / "review.md"
            if dated >= since and spec.is_file():
                changes.append((spec.read_text(encoding="utf-8"),
                                review.read_text(encoding="utf-8") if review.is_file() else ""))
    return changes


def self_test() -> None:
    commits = [
        ("feat(x): a", "Change: ../codeplans/ArchForge/changes/2027-01-02-a\n"),
        ("fix(x): b", "why\n\nChange: ../codeplans/ArchForge/changes/2027-01-02-a\n"),
        ("fix(y): c", ""),
        ("Revert \"feat(x): a\"", ""),
    ]
    metrics = commit_metrics(commits)
    assert metrics["Commits"] == "4" and metrics["Fix share"] == "2/4 (50%)" and metrics["Reverts"] == "1"
    assert metrics["Traced commits"] == "2/4 (50%)" and metrics["Commits per change"] == "2"
    assert commit_metrics([])["Fix share"] == "0/0"
    changes = [
        ("Date: 2027-01-02 · Status: done · Tier: T1", "Verdict: changes-required\n\nVerdict: approve\n"),
        ("Date: 2027-01-03 · Status: done", "Verdict: changes-required\n"),
        ("Date: 2027-01-04 · Status: draft · Tier: T2", ""),
    ]
    metrics = change_metrics(changes)
    assert metrics == {"Changes done": "2", "Reviewed changes": "1/2", "Tier mix": "T1: 1, unset: 1"}, metrics
    print("self-test ok")


def main() -> int:
    args = sys.argv[1:]
    if args == ["--self-test"]:
        self_test()
        return 0
    since = "30 days ago"
    if "--since" in args:
        index = args.index("--since")
        if index + 1 >= len(args):
            print("--since needs a value", file=sys.stderr)
            return 2
        since = args[index + 1]
    start = subprocess.run(["git", "log", "-1", "--date=short", "--pretty=%ad", f"--until={since}"],
                           capture_output=True, text=True, check=False).stdout.strip()
    since_date = datetime.date.fromisoformat(start) if start else datetime.date.min
    rows = {**commit_metrics(read_commits(since)), **change_metrics(read_changes(since_date)),
            **benchmark_metrics(read_benchmarks(since_date))}
    print(f"| Metric (since {since}) | Value |\n|---|---|")
    for name, value in rows.items():
        print(f"| {name} | {value} |")
    return 0


if __name__ == "__main__":
    sys.exit(main())

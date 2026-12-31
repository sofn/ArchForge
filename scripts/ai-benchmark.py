#!/usr/bin/env python3
"""Record real agent runs; preserve the first gate, including failures.

start --change DATE-topic --task TASK --workdir CHECKOUT --agent NAME [--model MODEL]
gate --change DATE-topic --run-id ID --phase first|final -- COMMAND [ARG ...]
finish --change DATE-topic --run-id ID [--human-diff PATCH]

Evidence always goes into this project's change archive. Unknown human edits or
model metadata remain null; the collector never infers them from Git authors.
"""
import argparse
from datetime import datetime, timezone
import hashlib
import json
import platform
from pathlib import Path
import re
import subprocess
import time
import uuid

TASKS = ("business-module", "meta-evolution", "contract-to-page")
ARCHIVES = Path(__file__).resolve().parents[2] / "codeplans/ArchForge/changes"


def run_directory(change, run_id):
    if not re.fullmatch(r"\d{4}-\d{2}-\d{2}-[a-z0-9][a-z0-9-]*", change):
        raise ValueError("Change must be a dated archive directory name")
    if not re.fullmatch(r"[a-f0-9]{32}", run_id):
        raise ValueError("Run ID must be the generated 32-character identifier")
    archive = ARCHIVES / change
    if not (archive / "spec.md").is_file():
        raise ValueError("The change must have a spec.md before measuring a run")
    return archive / "benchmarks" / run_id


def start(change, task, workdir, agent, model=None):
    run_id = uuid.uuid4().hex
    folder = run_directory(change, run_id)
    folder.mkdir(parents=True, exist_ok=False)
    source = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=workdir, text=True).strip()
    java = subprocess.run(["java", "-version"], capture_output=True, text=True, check=False)
    state = {"run_id": run_id, "task_id": task, "started_at": datetime.now(timezone.utc).isoformat(),
             "_started_monotonic": time.monotonic(), "_workdir": str(Path(workdir).resolve()),
             "source_commit": source, "agent": {"name": agent, "model": model},
             "environment": {"platform": platform.platform(), "python": platform.python_version(),
                             "java": (java.stderr or java.stdout).splitlines()[0] if java.returncode == 0 else None}}
    (folder / "state.json").write_text(json.dumps(state, indent=2) + "\n")
    return state


def gate(change, run_id, phase, command):
    folder = run_directory(change, run_id)
    state = json.loads((folder / "state.json").read_text())
    field = phase + "_gate"
    if field in state or (folder / "result.json").exists():
        raise ValueError("A recorded gate is immutable; do not retry until green")
    if not command:
        raise ValueError("Provide the actual gate command after --")
    started = time.monotonic()
    log = folder / (phase + ".log")
    with log.open("wb") as output:
        result = subprocess.run(command, cwd=state["_workdir"], stdout=output, stderr=subprocess.STDOUT, check=False)
    state[field] = {"command": command, "exit_code": result.returncode,
                    "elapsed_seconds": round(time.monotonic() - started, 6), "log": log.name,
                    "sha256": hashlib.sha256(log.read_bytes()).hexdigest()}
    (folder / "state.json").write_text(json.dumps(state, indent=2) + "\n")
    return result.returncode


def patch_lines(text):
    return sum(line.startswith(("+", "-")) and not line.startswith(("+++", "---"))
               for line in text.splitlines())


def finish(change, run_id, human_diff=None):
    folder = run_directory(change, run_id)
    state = json.loads((folder / "state.json").read_text())
    if "first_gate" not in state:
        raise ValueError("The first gate must be recorded, even if it failed")
    if (folder / "result.json").exists():
        raise ValueError("A completed result is immutable")
    workdir = state["_workdir"]
    dirty = subprocess.check_output(["git", "status", "--porcelain"], cwd=workdir, text=True)
    if dirty.strip():
        raise ValueError("Commit the benchmark implementation in its local checkout before finishing; dirty source is not reproducible")
    state["result_commit"] = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=workdir, text=True).strip()
    state["final_gate"] = state.get("final_gate", state["first_gate"])
    state["finished_at"] = datetime.now(timezone.utc).isoformat()
    state["elapsed_seconds"] = round(time.monotonic() - state.pop("_started_monotonic"), 6)
    if state["elapsed_seconds"] < 0:
        raise ValueError("The monotonic clock changed; elapsed time cannot be inferred")
    state.pop("_workdir")
    state["human_modified_lines"] = patch_lines(Path(human_diff).read_text()) if human_diff else None
    (folder / "result.json").write_text(json.dumps(state, indent=2) + "\n")
    return state


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    initial = commands.add_parser("start")
    initial.add_argument("--change", required=True)
    initial.add_argument("--task", choices=TASKS, required=True)
    initial.add_argument("--workdir", type=Path, required=True)
    initial.add_argument("--agent", required=True)
    initial.add_argument("--model")
    check = commands.add_parser("gate")
    check.add_argument("--change", required=True)
    check.add_argument("--run-id", required=True)
    check.add_argument("--phase", choices=("first", "final"), required=True)
    check.add_argument("command", nargs=argparse.REMAINDER)
    complete = commands.add_parser("finish")
    complete.add_argument("--change", required=True)
    complete.add_argument("--run-id", required=True)
    complete.add_argument("--human-diff", type=Path)
    args = parser.parse_args()
    try:
        if args.action == "start":
            result = start(args.change, args.task, args.workdir, args.agent, args.model)
            print(json.dumps({"run_id": result["run_id"], "task_id": result["task_id"]}))
        elif args.action == "gate":
            command = args.command[1:] if args.command[:1] == ["--"] else args.command
            return gate(args.change, args.run_id, args.phase, command)
        else:
            print(json.dumps(finish(args.change, args.run_id, args.human_diff), indent=2))
    except (ValueError, OSError, subprocess.SubprocessError) as error:
        parser.error(str(error))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

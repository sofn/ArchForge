import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("benchmark", Path(__file__).with_name("ai-benchmark.py"))
benchmark = importlib.util.module_from_spec(spec)
spec.loader.exec_module(benchmark)
metric_spec = importlib.util.spec_from_file_location("metrics", Path(__file__).with_name("ai-metrics.py"))
metrics = importlib.util.module_from_spec(metric_spec)
metric_spec.loader.exec_module(metrics)


class BenchmarkTest(unittest.TestCase):
    def test_first_failure_cannot_be_replaced_by_a_green_retry(self):
        with tempfile.TemporaryDirectory() as folder, patch.object(benchmark, "ARCHIVES", Path(folder)):
            archive = Path(folder) / "2026-12-31-fixture"
            archive.mkdir()
            (archive / "spec.md").write_text("Approved test fixture")
            checkout = Path(folder) / "checkout"
            subprocess.run(["git", "init", "-q", str(checkout)], check=True)
            subprocess.run(["git", "-C", str(checkout), "-c", "user.name=fixture", "-c",
                            "user.email=fixture@example.invalid", "commit", "--allow-empty", "-qm", "fixture"], check=True)
            run = benchmark.start(archive.name, "business-module", checkout, "test-agent")
            command = [sys.executable, "-c", "print('actual failure'); raise SystemExit(7)"]
            self.assertEqual(7, benchmark.gate(archive.name, run["run_id"], "first", command))
            with self.assertRaises(ValueError):
                benchmark.gate(archive.name, run["run_id"], "first", [sys.executable, "-c", "pass"])
            self.assertEqual(0, benchmark.gate(archive.name, run["run_id"], "final", [sys.executable, "-c", "pass"]))
            result = benchmark.finish(archive.name, run["run_id"])
            self.assertEqual(7, result["first_gate"]["exit_code"])
            self.assertEqual(0, result["final_gate"]["exit_code"])
            self.assertEqual(run["source_commit"], result["result_commit"])
            self.assertIsNone(result["human_modified_lines"])
            self.assertIsNone(result["agent"]["model"])
            self.assertGreater(result["elapsed_seconds"], 0)
            recorded = json.loads((archive / "benchmarks" / run["run_id"] / "result.json").read_text())
            self.assertEqual(result, recorded)
            with self.assertRaises(ValueError):
                benchmark.finish(archive.name, run["run_id"])

    def test_result_commit_identifies_the_measured_implementation_and_dirty_source_is_rejected(self):
        with tempfile.TemporaryDirectory() as folder, patch.object(benchmark, "ARCHIVES", Path(folder)):
            archive = Path(folder) / "2026-12-31-fixture"
            archive.mkdir()
            (archive / "spec.md").write_text("Approved test fixture")
            checkout = Path(folder) / "checkout"
            subprocess.run(["git", "init", "-q", str(checkout)], check=True)
            commit = ["git", "-C", str(checkout), "-c", "user.name=fixture", "-c",
                      "user.email=fixture@example.invalid", "commit"]
            subprocess.run(commit + ["--allow-empty", "-qm", "baseline"], check=True)
            run = benchmark.start(archive.name, "meta-evolution", checkout, "test-agent")
            (checkout / "implementation.txt").write_text("actual candidate")
            self.assertEqual(0, benchmark.gate(archive.name, run["run_id"], "first", [sys.executable, "-c", "pass"]))
            with self.assertRaisesRegex(ValueError, "Commit the benchmark implementation"):
                benchmark.finish(archive.name, run["run_id"])
            subprocess.run(["git", "-C", str(checkout), "add", "implementation.txt"], check=True)
            subprocess.run(commit + ["-qm", "candidate"], check=True)
            result = benchmark.finish(archive.name, run["run_id"])
            self.assertNotEqual(result["source_commit"], result["result_commit"])
            self.assertEqual("actual candidate", subprocess.check_output(
                ["git", "show", result["result_commit"] + ":implementation.txt"], cwd=checkout, text=True))
            self.assertEqual(0, result["first_gate"]["exit_code"])

    def test_human_patch_counts_only_actual_added_and_removed_lines(self):
        self.assertEqual(2, benchmark.patch_lines("--- a/test\n+++ b/test\n@@ -1 +1 @@\n-old\n+new\n context\n"))
        self.assertEqual(0, benchmark.patch_lines(""))

    def test_archive_and_run_identifiers_cannot_escape_the_archive(self):
        for change, run in (("../../victim", "a" * 32), ("2026-12-31-fixture", "../victim")):
            with self.subTest(change=change, run=run), self.assertRaises(ValueError):
                benchmark.run_directory(change, run)

    def test_metrics_preserve_first_failures_and_unknown_human_edits(self):
        runs = [{"finished_at": "fixture", "first_gate": {"exit_code": 7},
                 "final_gate": {"exit_code": 0}, "elapsed_seconds": 30, "human_modified_lines": None},
                {"finished_at": "fixture", "first_gate": {"exit_code": 0},
                 "elapsed_seconds": 10, "human_modified_lines": 4},
                {"first_gate": {"exit_code": 0}}]
        result = metrics.benchmark_metrics(runs)
        self.assertEqual("2", result["Benchmark runs"])
        self.assertEqual("1/2", result["First gate pass"])
        self.assertEqual("1/2", result["Human edit measurements"])
        self.assertEqual("4", result["Human modified lines (median)"])
        self.assertEqual("20.0", result["Benchmark seconds (median)"])
        self.assertEqual("unmeasured", metrics.benchmark_metrics([])["Human modified lines (median)"])


if __name__ == "__main__":
    unittest.main()

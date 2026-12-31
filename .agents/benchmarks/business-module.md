# Business module benchmark

Task ID: `business-module`. Freeze this task before starting the timer.

From a clean ArchForge checkout, create a business module named `benchmark-task` using the CLI and the task reference. Provide paginated search, create, detail, update and delete for a named work item with a due date and owner. Queries and commands must honor the current user's self/department data scope. A stale update must fail instead of overwriting another edit. Do not change existing architecture or analysis rules.

Verification: compile, Checkstyle, affected behavioral tests and the existing architecture gates. Include a self-scoped reader who cannot see or modify another owner's work. Record the first verification command and its real exit code, the final result, human-authored patch lines if measured, total elapsed time, source commit, agent/model metadata when available, and environment.

Use `scripts/ai-benchmark.py start` before the first implementation operation. Record the first gate even if it fails. Work in an isolated checkout; do not publish, merge or deploy the benchmark module.

# 0022. Shared pagination and bounded agent tooling

Date: 2026-12-31
Status: accepted

## Context

Task and generated modules duplicate page DTOs and query predicates. A generated module cannot depend on a server
DTO. Agent tools need explicit write boundaries and measurements from actual runs. Metadata runtime grants must
address individual tables rather than granting access to every business table.

## Decision

- `common-base` owns `common.api.dto.PageResponse<T>` with JSON fields `list`, `total`, `pageSize`, `currentPage`.
  Business modules and code generation consume this contract without a server dependency.
- Generated services use typed internal `@Query` criteria and `QueryHelp`, retaining logical deletion and data
  scope. The committed golden module is regenerated through the official generator and checked by every gate.
- Repository-bound MCP generation and migration tools preview by default. Only explicit `apply: true` writes.
  Generation preserves modified files and existing Flyway migrations; migrations use the module-aware aggregate.
- Three fixed English benchmark tasks record first gate results, elapsed time and measured human edits in an
  isolated worktree. Missing measurements stay missing; history and estimates are not evidence.
- Runtime metadata actions check `<tableCode>:list|add|edit|remove|import|export`; detail uses `list`. The table
  catalog filters readable enabled definitions before pagination. Designer permissions remain separate.
  Coverage gates must exhaustively verify Admin login and the target-table authorizer for runtime handlers,
  while retaining static designer permissions. Cross-table negative tests verify this replacement contract.
  The runtime method marker is executed by an Admin-only aspect before data scope. Explicit gated designer read
  paths retain disabled-definition management without adding designer service dependencies to production runtime.

## Consequences

The JSON page shape is compatible; generated Java callers replace entity-specific PageResult types. Existing
metadata roles need per-table grants. Independent CLI `new` and `module new` remain usable outside the source
repository; metadata generation and migration tooling keep their documented repository boundary.

## Alternatives considered

Server page DTOs invert dependencies; duplicated DTOs drift. Static metadata data permissions grant excessive
cross-table access. Automatic apply and inferred benchmark numbers hide the outcome an owner needs to review.

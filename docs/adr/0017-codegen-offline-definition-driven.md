# 0017. Codegen is an offline, definition-driven scaffolder verified by a golden module

Date: 2026-12-21
Status: accepted

## Context

The code generator was the one path that wrote code into the repository without passing a gate. A module generated
from a committed definition failed `compileJava` (six NullAway errors) and `spotlessCheck`, used star imports, had no
`package-info.java`, and its layout (`generated.<x>.{domain,dao,dto,service,rest,error}`) contradicted ADR-0001 and
ADR-0010. It ran only inside a live server (an authenticated HTTP call) or through a runner addressed by database id
(against ADR-0008). `overwrite` deleted the output directory, business code included. Its tests asserted that the
output contained certain strings and never compiled it. Meanwhile an agent can write a CRUD module by hand — but a
hundred modules written that way differ in a hundred small ways, each needing review.

## Decision

- Three layers. Pure CRUD needs no code: the meta-table runtime serves it from the definition. When a table needs
  behaviour, the generator emits the deterministic skeleton in the ADR-0016 shape — entity, migration, menu and
  permission seed, error codes, request/response types, controller, a module-local ArchUnit test — and the business
  logic is written (by an agent or a person) on top of it, under the same gates.
- The repository commits `archforge-codegen-golden`, a module produced by the generator. It is an ordinary Gradle
  subproject under every gate, with no exclusions. `GoldenModuleFreshnessTest` regenerates it and fails on any
  difference other than whitespace.
- The generator runs offline from a definition YAML (`CodeGenCli`, wrapped by `archforge meta generate`): no
  database, no Spring context, a `--dry-run` that prints the file plan.
- Generation never deletes. A manifest in the module (`.archforge/codegen.json`) records a whitespace-insensitive
  fingerprint per file; a later run updates a file only when nobody changed it since, and reports the others.
- Frontend page templates are generated only when a frontend directory is given.

## Consequences

- A template change that produces code the gates reject fails the golden module's build, not a user's.
- The HTTP endpoint keeps working; its `overwrite` flag now means "update what is still as generated".
- `MetaTableGenerateCliRunner` (database id, no callers) is deleted.
- The generated error-code module number is explicit or in 50..99 — never above the two digits the formula has.

## Alternatives considered

- Drop the generator and let agents write every module: no determinism, per-module review cost, drift between
  modules; the contract-bound artifacts (DDL, permission strings, menu seed) are where small inconsistencies hurt.
- Compile the generated sources inside a unit test: needs Lombok and Error Prone wired by hand and would still not be
  the project's real gate chain.

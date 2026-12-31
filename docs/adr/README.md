# Architecture Decision Records

ADRs record **structural decisions that are expensive to reverse** — module
boundaries, persistence topology, analysis gates, contract ownership. They do
not record feature work, bugfixes, or tunable configuration.

## When to write one

Write an ADR when a change:

- adds/removes/merges a Gradle module, top-level package, or persistence unit
- changes a cross-module contract or a `@NamedInterface` boundary
- introduces or tightens a static-analysis / CI gate
- picks one of two plausible designs where the loser stays tempting

Do not write ADRs for: local refactors, dependency bumps, DTO/field changes,
test additions.

## Format

- File: `docs/adr/NNNN-kebab-title.md`, sequential number, never reuse.
- Use `0000-template.md`. Keep it under ~60 lines — the point is the *why*,
  not a second architecture doc.
- Status: `accepted` | `deprecated` | `superseded by NNNN`.
- An ADR is a snapshot of a decision at merge time. When reality changes,
  mark it `superseded` and write a new one — never edit history silently
  (typo/clarity fixes are fine).

## Index

| # | Title | Status |
|---|-------|--------|
| 0000 | [ADR template](0000-template.md) | — |
| 0001 | [Domain modules: api + internal only](0001-api-internal-layout.md) | accepted |
| 0002 | [One EntityManagerFactory per datasource group](0002-single-emf-per-datasource.md) | accepted |
| 0003 | [Shared contracts live in common-base, never infrastructure](0003-contracts-in-common-base.md) | accepted |
| 0004 | [NullAway enforced at ERROR on all source sets](0004-nullaway-error.md) | accepted |
| 0005 | [Service placement: api.service + internal.service, runtime via ports](0005-service-placement.md) | accepted |
| 0006 | [Dual-process topology + all-in-one packaging](0006-dual-process-topology.md) | accepted |
| 0007 | [Meta definitions: file-first write authority via startup materialization](0007-meta-definition-file-first-write-authority.md) | accepted |
| 0008 | [Meta runtime: definition registry + `tableCode` as the public identity](0008-meta-runtime-registry-tablecode-identity.md) | accepted |
| 0009 | [Staging/prod actuator on a management port; meta-table SQL and secrets hardening](0009-actuator-management-port-and-sql-hardening.md) | accepted |
| 0010 | [Repositories are internal; other modules read through api services](0010-repositories-are-internal.md) | accepted |
| 0011 | [sa-token instead of Spring Security + JWT](0011-sa-token-not-spring-security-jwt.md) | accepted |
| 0012 | [Four sibling repositories, not a monorepo](0012-sibling-repositories.md) | accepted |
| 0013 | [Spring Data JPA + static metamodel instead of MyBatis](0013-jpa-static-metamodel.md) | accepted |
| 0014 | [Coverage floors apply to the full test suite only](0014-coverage-floors-full-suite-only.md) | accepted |
| 0015 | [A gate must be able to fail, and a written rule must be a gate](0015-gates-must-be-able-to-fail.md) | accepted |
| 0016 | [L4 business modules are self-contained](0016-l4-modules-are-self-contained.md) | accepted |
| 0017 | [Codegen is an offline, definition-driven scaffolder verified by a golden module](0017-codegen-offline-definition-driven.md) | accepted |
| 0018 | [Web client: React SPA behind its own Node BFF](0018-web-client-spa-behind-node-bff.md) | accepted |
| 0019 | [Example modules: task is the copyable reference, cms is the capability tour](0019-example-modules-task-reference-cms-tour.md) | accepted |
| 0020 | [Product delivery and secret gates](0020-product-delivery-and-secret-gates.md) | accepted |
| 0021 | [Release distribution contract](0021-release-distribution-contract.md) | accepted |
| 0022 | [Shared pagination and bounded agent tooling](0022-shared-pagination-and-agent-tooling.md) | accepted |
| 0023 | [Account safety boundaries and capability scope](0023-capability-scope-and-account-safety.md) | accepted |
| 0024 | [Client contract references during review](0024-client-contract-review-refs.md) | accepted |
| 0025 | [Remove unused capabilities and clarify department metadata](0025-remove-unused-capabilities-and-department-naming.md) | accepted |

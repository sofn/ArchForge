# Spec: WP-0 baseline fix — Docker-less verify green

Date: 2026-12-21 · Status: done · Tier: T2

## Background & Goals

`./gradlew verify -PexcludeTags=slow` fails on a clean `main` even though it is the documented Docker-less entry point.
Close G-01 of the AI-native L4 assessment: the inner-loop verification entry must be green.

## Current State (verified)

- `build.gradle.kts` `checkSlowTags` only matched `org.testcontainers`; `AdminApiIntegrationTest.groovy` delegates to
  `AbstractIntegrationTest.registerInfrastructureProperties` and carries no `@Tag("slow")` (Spock cannot extend the
  JUnit base class).
- `build.gradle.kts` enforces per-module JaCoCo floors in filtered runs too; `archforge-trace-starter` drops to 0.78
  against a 0.92 floor when `@Tag("slow")` tests are excluded.
- `AGENTS.md` described the Docker-less floor inaccurately.

## Scope

### In
- Widen `checkSlowTags` to catch delegation to `registerInfrastructureProperties` and untagged `@SpringBootTest`.
- Tag `AdminApiIntegrationTest` with `spock.lang.Tag("slow")`.
- Skip `jacocoTestCoverageVerification` when `-PexcludeTags` or `-Ptags` is set (ADR-0014, D-4 approved).
- Make the `verify` banner report skipped coverage floors.
- Align `AGENTS.md` and record the pitfall.

### Out
- No floor values changed; CI keeps the full unfiltered suite.

## Data & API Changes

- Contract: none.
- DB: none.
- Config: none.

## Open Questions

- [x] D-4 approved by the owner in the 2026-12-21 session instruction to execute the plan to completion.

## HARD-GATE Confirmations

- [x] D-4: floors skipped on filtered runs — approved by owner on 2026-12-21 (session instruction: complete the plan and verify).
- [x] Contract-sync rule checked (no API change).
- [x] No deleted-API resurrection.
- [x] Verification matrix planned.

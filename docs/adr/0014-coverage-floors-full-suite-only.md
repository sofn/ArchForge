# 0014. Coverage floors apply to the full test suite only

Date: 2026-12-21
Status: accepted

## Context

The per-module JaCoCo floors (root `build.gradle.kts`, `coverageFloors`) were measured with every test running. The
documented Docker-less entry point, `./gradlew verify -PexcludeTags=slow`, leaves the container-backed tests out, so
coverage drops and the floors fail: `archforge-trace-starter` reports 0.78 against a floor of 0.92 on a clean `main`.
An agent in a sandbox without Docker therefore could never get a green `verify`, whatever it changed.

## Decision

`jacocoTestCoverageVerification` runs only when no test filter is given. A run with `-PexcludeTags=…` or `-Ptags=…`
skips it; the `verify` banner prints `[SKIP] coverage floors`. CI runs the unfiltered suite and keeps enforcing every
floor unchanged.

## Consequences

- `./gradlew verify -PexcludeTags=slow` is green on a clean checkout and means: every gate except coverage floors
  and the container-backed tests.
- No floor value changes. Raising one is still allowed, lowering one still needs its own ADR.
- A change is not done until CI (full suite) is green — the Docker-less run is the inner loop, not the verdict.

## Alternatives considered

- A second, lower set of floors for filtered runs: two numbers per module to maintain, and the lower one would be the
  one people look at.
- Untagging the non-container `@SpringBootTest`s: the tag also keeps the inner loop fast, and coverage would still
  depend on which tests happen to need a container.

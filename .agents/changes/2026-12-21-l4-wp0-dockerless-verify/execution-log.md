# Execution Log: WP-0 baseline fix — Docker-less verify green

## 2026-12-21 — round 1

**Changed**:
- `build.gradle.kts`: widened `checkSlowTags` (delegation to `registerInfrastructureProperties`, untagged `@SpringBootTest`); `jacocoTestCoverageVerification` gets `onlyIf` skipping on `-PexcludeTags`/`-Ptags`; `verify` banner prints `[SKIP] coverage floors (need the full suite — enforced by CI)`.
- `archforge-server-admin/src/test/groovy/com/lesofn/archforge/server/admin/controller/AdminApiIntegrationTest.groovy`: `import spock.lang.Tag`, `@Tag("slow")`.
- `docs/adr/0014-coverage-floors-full-suite-only.md` (new), `docs/adr/README.md`.
- `AGENTS.md`, `.agents/memory/pitfalls/build.md`.

**Commands**:
```
$ ./gradlew checkSlowTags --console=plain
BUILD SUCCESSFUL in 32s

$ ./gradlew :archforge-server-admin:compileTestGroovy --console=plain
BUILD SUCCESSFUL in 8s

$ ./gradlew verify -PexcludeTags=slow --console=plain
> Task :archforge-server-admin:jacocoTestCoverageVerification SKIPPED
...
| ARCHFORGE VERIFY
| [PASS] compile + spotless
| [PASS] checkstyle + errorprone/nullaway + spotbugs
| [PASS] forbiddenapis (incl. test-skip annotation ban)
| [PASS] unit + integration tests (excluded tags: slow)
| [PASS] archunit contract
| [SKIP] coverage floors (need the full suite — enforced by CI)
| Result: PASS
BUILD SUCCESSFUL in 1m 50s
EXIT=0

$ grep -c "jacocoTestCoverageVerification SKIPPED" /tmp/wp0-verify.log
17
```

**Findings**: Spock spec was missed by `checkSlowTags`; after the widened predicate it is covered by its new
`spock.lang.Tag("slow")`. All 17 coverage verification tasks are skipped in filtered runs, as ADR-0014 specifies.
**Warnings**: Gradle deprecation notices only; non-blocking.
**Skipped**: none.
**Services**: none.

## Metrics at archive

| Metric (since 2026-12-01) | Value |
|---|---|
| Commits | 128 |
| Fix share | 57/128 (44%) |
| Reverts | 0 |
| Traced commits | 1/128 (0%) |
| Commits per change | 1 |
| Changes done | 16 |
| Reviewed changes | 6/16 |
| Tier mix | T2: 6, unset: 10 |

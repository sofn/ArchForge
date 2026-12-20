# Execution Log: unchecked-modules audit Medium (M1–M17) fixes

## 2026-12-20 — T1–T9 complete

### Commits (`ArchForge` `main`)

| Task | Scope | Commit | Summary |
|------|-------|--------|---------|
| Plan | Plan | `12478855` | `docs(changes): plan Medium (M1-M17) fixes from the 2026-12-20 unchecked-modules audit` |
| T1 | M1 | `ca2ddbed` | `fix(cli): parse JSON-RPC 2.0 properly in McpServerMode, ignore notifications, echo id, add inputSchema` |
| T2 | M2–M5 | `60ec09c4` | `fix(cli): preserve shell env precedence, verify PID start timestamp, and keep .env RSA keypairs consistent` |
| T3 | M7–M11 | `58697479` | `fix(cli): fix LogsCommand --stack, YamlConfigPatcher web yaml, TemplateWriter symlinks, scaffold subprojects, and DoctorCommand java check` |
| T4 | M12 | `ac165e16` | `fix(meta): fix composite unique diff, DROP-before-RENAME, ALTER TYPE defaults, boolean/array defaults, and FULLTEXT simple config` |
| T5 | M13, M14 | `fb154cc9` | `fix(codegen): escape LIKE metachars, align @Column and UpdateRequest, cap pageSize, and remove star imports` |
| T6 | M15 | `ed9ff96a` | `fix(meta): harden MetaTableValidator GEO/REFERENCE/ENUM/DECIMAL/required checks and wrap convertValue errors` |
| T7 | M16 | `2c8ceac9` | `fix(redis): avoid NPE on expire/keys, cap SCAN keys, and batch setCacheSet into one SADD` |
| T8 | M17 | `c770e5d7` | `fix(json): close URL streams with timeouts, write valid JSON in toFile, and avoid double-encoding objects in update` |
| T9 | Close-out | (this commit) | Allow non-blank image URLs or fileIds in `MULTI_IMAGE`, fix `CliOpsMediumTest` SpotBugs NP check, archive `execution-log.md` |

### Verification Evidence

- **Contract sync**: `./gradlew generateOpenApi` → `BUILD SUCCESSFUL in 1m 15s`, zero diff on `spec/openapi.yaml`.
- **Full backend gate**: `./gradlew verify` →
  ```
  ============================================================
   ARCHFORGE VERIFY
   [PASS] compile + spotless
   [PASS] checkstyle + errorprone/nullaway + spotbugs
   [PASS] forbiddenapis (incl. test-skip annotation ban)
   [PASS] unit + integration tests
   [PASS] archunit contract + coverage floors
   Result: PASS
  ============================================================
  BUILD SUCCESSFUL in 4m 2s
  ```

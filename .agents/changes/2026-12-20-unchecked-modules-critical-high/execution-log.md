# Execution Log: unchecked-modules audit Critical (C1–C3) & High (H1–H11) fixes

## 2026-12-20 — T1–T12 complete

### Commits (`ArchForge` `main`)

| Task | Commit | Summary |
|------|--------|---------|
| Plan | `c8ae0666` | `docs(changes): plan Critical and High fixes from the 2026-12-20 unchecked-modules audit` |
| T1 (C1) | `db0a61be` | `fix(meta): prevent 32-bit int overflow in decimal default bounds check (OOM DoS)` |
| T2 (C2) | `65f8cba4` | `fix(codegen): prevent deleting project root or git repo and block symlink escapes in MetaTableCodeGenerator` |
| T3 (C3) | `4d650666` | `fix(codegen): validate basePath and apply context-aware escaping across all templates` |
| T4 (H1) | `2b3eb6e5` | `fix(codegen): bind generated menus to admin role_id=1, use V18 menu_type=1, and avoid LIKE wildcard` |
| T5 (H2) | `342772df` | `fix(meta): persist non-DDL column edits, flush soft-deletes before saveAll, and preserve column audit fields` |
| T6 (H3) | `4db301db` | `fix(meta): preserve arrayElementType and physical nullability on import; check global table_code collisions` |
| T7 (H4) | `10abc25a` | `fix(redis): bind RedisUtil.setCacheList to Collection overload instead of varargs nesting` |
| T8 (H5, H6) | `996f4fdd` | `fix(json): fix Jackson 3 getAsObject/getAsList/getAsBigInteger/NullNode/isJson and isolate HTTP @Sensitive mapper` |
| T9 (H7, H8) | `76ca4ab0` | `fix(meta): harden array element parsing, enable FAIL_ON_TRAILING_TOKENS, and enforce exact integer coercion` |
| T10 (H9, H10) | `1273b2f8` | `fix(cli): pipe DB password sync over psql stdin and enforce 0600 permissions on .env and backups` |
| T11 (H11) | `91e77796` | `fix(cli): validate MetaCommand --table, quote --args, and validate --group/--package in scaffold commands` |
| T12 (Close-out) | (this commit) | Remove `api -> internal` import in `MetaTableCodeGenerator`, sync `spec/openapi.yaml` (`PreviewColumn.arrayElementType` & `nullable`), archive `execution-log.md` |

### Verification Evidence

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
  BUILD SUCCESSFUL in 2m 49s
  ```
- **Contract sync**:
  - `./gradlew generateOpenApi`: updated `spec/openapi.yaml` (+4 lines for `TableImportPreview.PreviewColumn.arrayElementType` and `nullable`).
  - `ArchForgeAdmin`: `pnpm gen:api` (+2 lines in `src/types/schema.d.ts`), `pnpm typecheck` PASS, `pnpm test` (12 files / 40 tests) PASS.
  - `ArchForgeWeb`: `pnpm gen:api` (+2 lines in `apps/web/src/types/schema.d.ts`), `pnpm typecheck` PASS, `pnpm test` (10 files / 29 tests) PASS.

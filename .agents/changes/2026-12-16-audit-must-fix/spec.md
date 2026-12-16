# Spec: fix the eight must-fix findings of the 2026-12-16 audit

Date: 2026-12-16 · Status: done 2026-12-16 (approved the same day)

## Background & Goals

The audit report `../codeplans/ArchForge/report/2026-12-16-code-audit.md` lists eight must-fix findings (1–8).
The owner asked to fix them. Findings 9–32 are not part of this change.

## Current State (verified 2026-12-16, `main` @ 2d67fce2)

| # | Finding | Where |
|---|---------|-------|
| 1 | The JSON-filter key becomes part of a named-parameter name; a tab in the key ends the name and the rest is raw SQL (reproduced with a throwaway test) | `MetaTableCrudServiceImpl.buildWhereClause` — `MetaTableCrudServiceImpl.java:232,328,332` |
| 2 | `findByUsername/findByEmail/findByPhoneNumber` return `SysUser` in a `@NullMarked` package; Spring Data throws `EmptyResultDataAccessException` instead of returning null. `POST /web/login` with an unknown account is HTTP 500 (reproduced live, also on `f9b21a0d`); the admin login answers 10132 with an ERROR stack | `SysUserRepository.java:11,13,15`, `SysUserServiceImpl.java:50,58,69`, `LoginService.login` |
| 3 | `VerificationCodeService.verify` has no attempt limit; `/web/verification-code/send`, `/web/register`, `/web/forgot-password`, `/web/reset-password` have no `@RateLimit` (`docs/specs/security.md` requires it) | `VerificationCodeService.java:96-106`, `WebAuthController.java:106,118,143,151` |
| 4 | The verification code is logged in clear in every profile | `VerificationCodeService.java:80` |
| 5 | `sys_user` has no unique constraint on `username` / `email`; admin create and rename do not check; a duplicate makes the single-result finder throw, so neither account can log in | `V1__init_schema.sql:4-27`, `AdminUserServiceImpl.createUser/updateUser` (`:125,:143`) |
| 6 | `arch-forge.security.trusted-proxies` is set nowhere, and `IpUtil.isTrustedProxy` only matches exact IPs (no CIDR), so behind nginx / the Next BFF every client has the proxy's address: the login rate limit is site-wide and audit IPs are useless | `IpUtil.java:219,249-259`; no yaml/compose/Dockerfile sets it |
| 7 | Every `application/json` body is copied into memory without a size limit, before authentication | `RepeatableRequestWrapper.java:21`, `RepeatableFilter.java:21` |
| 8 | Any self-registered C-end user reads the last 20 **admin** operation logs; `/web/dashboard/metrics` lists every session in Redis on each call | `WebNoticeController.java:24`, `WebNoticeService.latestOperationLogs`, `WebDashboardService.java:30` |

`ArchForgeWeb` calls both endpoints of finding 8 (`apps/web/src/lib/api/server.ts:121,126`, `user.ts:9,17`).
The dev database has no duplicate usernames or emails.

## Scope

### In

1. Parameter names for filters come from a counter (`filter_0`, `filter_1`, …), never from the key.
2. The three repository finders return `Optional<SysUser>`. An unknown, disabled or role-less account answers
   **exactly like a wrong password** on both servers (same code, same HTTP status, no ERROR stack).
3. A verification code dies after 5 wrong guesses (counter in Redis, same lifetime as the code). `@RateLimit` by IP
   on the four endpoints: send / forgot-password 5 per minute, register / reset-password 10 per minute.
4. The code leaves that log line.
5. Flyway `V29`: partial unique indexes `uq_sys_user_username (username)` and
   `uq_sys_user_email (email) WHERE email <> ''` — soft-deleted rows included, because the finders read them too (amended in T5). The migration first counts duplicates and aborts
   with a message naming them — it never deletes or renames a row. Admin create / rename check first and answer with
   a business error; a lost race surfaces as the same error, not a 500. Web registration likewise.
6. `IpUtil.isTrustedProxy` understands CIDR (IPv4 and IPv6). `arch-forge.security.trusted-proxies` gets a value in
   every shipped shape: `${TRUSTED_PROXIES:…}` in the prod and staging profiles of both applications; all-in-one
   defaults to loopback (nginx and Next live in the same container); the compose files default to Docker's private
   range `172.16.0.0/12` and pass `TRUSTED_PROXIES` through. Outside dev/test an empty list logs one WARN at start.
7. A JSON body larger than `arch-forge.security.max-json-body-bytes` (default 2 MiB) is refused with HTTP 413 before
   it is buffered — by `Content-Length` when present, otherwise by a bounded read.
8. Per the owner's choice (see Open Questions).

Every fix is test-first: the test is written, seen failing for the right reason, then made to pass.

### Out

- Findings 9–32 (session revocation, refresh-token lifetime, role gate, scheduler allow-list, page sizes, …).
- Case-insensitive uniqueness of usernames / emails (the finders are exact-match today; the index matches them).
- Changes to ArchForgeAdmin. ArchForgeWeb only if option B of finding 8 is chosen.

## Business Rules

- No account-existence oracle: unknown account, wrong password, disabled account → one answer.
- Nothing is allowed by default: an over-limit body, a sixth guess, a duplicate name are refused, not truncated or
  silently repaired.
- The uniqueness migration fails closed on existing duplicates; the operator resolves them.

## Data & API Changes

- Contract: new error responses only (413 on oversized JSON; duplicate-user business error). Finding 8 option B
  removes `GET /web/operation-logs` — a breaking change, regenerated with `./gradlew generateOpenApi`.
- DB: `V29__sys_user_unique_username_email.sql` in `db/migration/__root/`.
- Config: `arch-forge.security.max-json-body-bytes`; env `TRUSTED_PROXIES` in compose and the prod/staging profiles.
- Error codes: a "username / email already in use" code if `AdminUserErrorCode` has none — registered in
  `docs/specs/error-codes.md` (checked by `scripts/check-error-codes.py`).
- Docs: `docs/specs/security.md` (rate limits, trusted proxies, body limit), `AGENTS.md` Breaking Changes.

## Risks

- **V29 aborts start-up on a database that already holds duplicates** (intended). The dev DB has none; the
  all-in-one and any production database were not inspected.
- **Trusted-proxy defaults**: trusting `172.16.0.0/12` is right for the shipped compose networks; a deployment that
  exposes the application port to that range directly must override `TRUSTED_PROXIES`.
- **2 MiB JSON limit** can refuse a legitimate very large article; it is configurable.
- Unknown-account answers change from `10132` / HTTP 500 to the wrong-password answer — clients that special-cased
  10132 see a different code (ArchForgeAdmin and ArchForgeWeb do not).
- Rollback: one commit per finding.

## Open Questions

- [x] Finding 8 → owner chose **A**. (Options were) **A** keep both endpoints and the contract — `/web/operation-logs` returns only the caller's own
  entries (so nothing for C-end users today), the online count is cached for 60 s; or **B** delete
  `/web/operation-logs` in the backend and its use in ArchForgeWeb (breaking, second repository). → owner
- [x] Push → owner: straight to `main`

## HARD-GATE Confirmations

- [x] Contract-sync rule checked (regenerate in the same change; breaking only under option B)
- [x] No deleted-API resurrection
- [x] Verification matrix planned (`test-spec.md`)

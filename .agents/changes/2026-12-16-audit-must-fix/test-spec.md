# Test Spec: audit must-fix 1–8

## Scope matrix

| Layer | In scope | Out of scope / skipped (+ reason) |
|-------|----------|-----------------------------------|
| Unit | filter parameter names; `IpUtil` CIDR; `RepeatableFilter` limit; rate-limit annotation coverage; `SysUserServiceImpl` with `Optional` | — |
| Integration (Testcontainers) | unknown-account login on both servers; verification-code attempts (Redis); duplicate user refused; V29 on a database with duplicates; C-end user cannot read admin operation logs | rate limiting itself (the aspect is switched off in the `test` profile — coverage test + live check instead) |
| Smoke (real jars, dev) | unknown login, 413, sixth guess, client IP behind a trusted proxy header | prod deployment behind real nginx |
| Contract | regenerate + diff; `oasdiff breaking` only if option B | — |

## Cases

| Case | Given | When | Then | Type |
|------|-------|------|------|------|
| Injection | searchable JSON column | filter keys `extra.a` and `extra.a<TAB>OR<TAB>1=1<TAB>--` | substituted SQL contains no attacker text outside a string literal | unit |
| Unknown account (web) | no such user | `POST /web/login` | same status and body as a wrong password | integration |
| Unknown account (admin) | no such user | `LoginService.login` | `USERNAME_PASSWORD_ERROR`, failure counted | unit |
| Guess limit | a valid code | 5 wrong guesses, then the right code | refused; a new code must be requested | integration |
| Rate-limit coverage | — | reflect over `WebAuthController` | send, forgot, register, reset carry `@RateLimit` | unit |
| Duplicate username | user `dup` exists | admin creates / renames to `dup` | business error, one row | integration |
| V29 on duplicates | two live rows with one username | migrate to 29 | migration fails, message names the username, no row changed | integration |
| CIDR | `trusted-proxies = 10.0.0.0/8` | peer `10.1.2.3` sends `X-Forwarded-For: 203.0.113.9` | client IP is `203.0.113.9`; peer `11.0.0.1` is not trusted | unit |
| Body limit | limit 2 MiB | `Content-Length: 3 MiB`, and a chunked 3 MiB body | 413, controller never called | unit |
| Operation log | C-end user logged in | `GET /web/operation-logs` | no admin entry (A) / 404 (B) | integration |

## Environment

- Docker required: yes (Testcontainers; dev PostgreSQL + Redis for the smoke).
- Services started for the smoke are stopped by explicit PID afterwards.

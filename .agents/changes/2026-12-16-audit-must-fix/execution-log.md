# Execution Log: audit must-fix 1–8

Append-only. One block per work round. Never rewrite earlier entries.

## 2026-12-16 — round 1 (T1 filter key, T2 unknown account)

**Changed**: `MetaTableCrudServiceImpl.java`, `MetaTableCrudServiceImplTest.java`; `SysUserRepository.java`,
`SysUserServiceImpl.java`, `SysUserServiceImplTest.java`, `LoginService.java`, `LoginServiceTest.java`,
`UnknownAccountLoginIntegrationTest.java` (new).
**Commands**:
```
$ ./gradlew :archforge-builtin:archforge-meta-runtime:test --tests '*MetaTableCrudServiceImplTest*'        # RED
filterKeyNeverReachesTheSqlAsAParameterName() FAILED: … ->> '' LIKE ?<TAB>OR<TAB>1=1<TAB>-- ORDER BY …
$ ./gradlew spotlessApply <meta-runtime floor> :archforge-builtin:archforge-meta-runtime:test :archforge-server-admin:test --tests '*MetaTable*'   # GREEN
BUILD SUCCESSFUL in 1m 39s
$ ./gradlew :archforge-server-web:test --tests '*UnknownAccountLogin*' :archforge-server-admin:test --tests '*LoginServiceTest*' --continue   # RED
expected: <200 {"detail":"用户名或密码错误",…}> but was: <500 {"detail":"EmptyResultDataAccessException: Result must not be null",…}>
login_UnknownAccount_AnswersLikeAWrongPassword(): expected: <10101> but was: <10132>
$ ./gradlew spotlessApply compileJava compileTestJava checkstyleMain checkstyleTest          # GREEN
$ ./gradlew :archforge-builtin:archforge-admin-user:test :archforge-server-web:test :archforge-server-admin:test
BUILD SUCCESSFUL in 2m 19s
```
**Findings**: both tests failed for the audited reason before the fix. The admin login now answers 10101 for an
unknown, disabled or role-less account and still counts the failed attempt.
**Warnings**: none.
**Skipped**: —
**Services**: none.

## 2026-12-16 — round 2 (T3–T10)

**Changed**: `VerificationCodeService.java`, `WebAuthController.java`, V29 migration, `SysUserServiceImpl.java`,
`IpUtil.java`, `FilterConfigFactory.java`, `RepeatableFilter.java`, `RepeatableRequestWrapper.java`,
`ArchForgeProperties.java`, `WebNoticeService.java`, `WebDashboardService.java`, four prod/staging profiles, three
compose files, `docs/specs/security.md`, `AGENTS.md`, pitfalls; six new test classes and four extended ones.
**Commands** (each test was run and seen failing before its fix):
```
RED  VerificationCodeServiceTest.verifyKillsTheCodeOnTheFifthWrongGuess — WantedButNotInvoked (delete)
RED  WebAuthRateLimitCoverageTest — "/verification-code/send has no @RateLimit"
RED  DuplicateUserIntegrationTest — 3 x "expected exception was not thrown"
RED  TrustedProxyCidrTest.aPeerInsideATrustedNetworkMaySetTheClientIp; TrustedProxyDeploymentTest
RED  RepeatableFilterTest — expected 413 but was 200 (2 cases)
RED  WebNoticeServiceTest.latestOperationLogsOnlyShowsTheCallersOwnEntries — expected 1 but was 2
RED  WebDashboardServiceTest.theOnlineCountIsNotRecountedOnEveryCall — TooManyActualInvocations
$ ./gradlew verify            # 1st: spotbugsTest NP in the new meta test (nullable array) -> guarded
 ARCHFORGE VERIFY … Result: PASS   BUILD SUCCESSFUL in 2m 40s   tests=966 skipped=1 failed=0   (was 948)
$ ./gradlew generateOpenApi && git diff --stat spec/openapi.yaml      -> no diff
$ java -jar archforge-server-web.jar (dev)   Flyway: "Successfully applied 1 migration … now at version v29"
unknown user:   200 {"detail":"用户名或密码错误",…}      wrong password: 200 {"detail":"用户名或密码错误",…}
3 MiB JSON:     413
6th try with the RIGHT code after 5 wrong ones: {"detail":"验证码错误或已过期",…}; no user row created
pg_indexes: uq_sys_user_username, uq_sys_user_email
```
**Findings**: all eight findings are closed with a test each. Deviations from the spec: the unique indexes cover
soft-deleted rows too (the finders read them — spec amended); `theMigrationStopsOnExistingDuplicates` was written
after V29 and passed on its first run, so it was never seen red; two existing unit tests were adapted
(`saveAndFlush` instead of `save`; the operation-log mapping test now sets the caller).
**Warnings**: V29 is now applied to the dev database. Rate limiting itself is off in the `test` profile and was
not exercised live. The all-in-one and production databases were not checked for duplicates.
**Skipped**: prod-topology smoke and the client e2e runs were not repeated for this change.
**Services**: server-web :8081 started and stopped; dev Redis and PostgreSQL containers stay up.

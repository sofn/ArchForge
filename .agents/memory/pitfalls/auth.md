# Pitfalls — auth / sa-token

- **Wildcard `"*:*:*"` matches literally per segment** — it only hits two-segment permissions like `system:user:list`; single-segment `meta-table:list` is NOT matched. Super-admin wildcard must be `"*"`. (verified via jshell `vagueMatch`, 2026-09)
- **`RequestContext.currentUid` was dead code**: its only writer `AuthResourceFilter` had `@Service` commented out and zero references — every `getCurrentUid()` returned 0. Post-sa-token, uid lives in `LoginContext` (session → `SystemLoginUser`). When auditing fields, trace the writer chain first.
- **`LoginContext.findAdminUser()` throws `SaTokenContextException`** when sa-token context is uninitialized (outer filters). Callers in filter chains must degrade gracefully.
- **Resolving uid without request context**: `StpAdminUtil.STP_LOGIC.getLoginIdByToken(token)` hits the dao token→loginId mapping — works outside request scope.
- **Captcha codes live in Redis**: `captcha:<uuid>` → JSON string; strip quotes before building the login request body.
- **Dead `/proxy` endpoint was an open redirect** — legacy `redirect:` + arbitrary url param. Deleted with the auth dead-code cleanup (commit 032fe8a7).
- **`@DataPermission` used to fail open**: the aspect skipped the scope when the user could not be resolved, and
  `MetaDataScopeProviderImpl` reads "no scope" as `all()`. The aspect now sets ONLY_SELF without a user id (= no rows).
  The scope lives in the request `RequestContext` — outside a request scope `DataScopeContextHolder.set` is a no-op, so
  tests must run inside `ScopedValueContext.runInScope`.
- **sa-token keeps its DAO in a static**, overwritten by each Spring test context that starts; Spring Framework 7 *pauses*
  idle cached contexts (stops SmartLifecycle beans such as `LettuceConnectionFactory`). A plain unit test touching
  `StpAdminUtil` can therefore inherit a stopped Redis connection — give it its own `SaTokenDaoDefaultImpl` and restore.
  The same static broke integration tests by class order alone (a context created earlier, resumed later, talked to
  another context's stopped Redis: every login answered 10132). server-admin tests rebind the DAO on every context
  start (`SaTokenDaoRebinder` in `src/test`); server-web has no such rebinder yet.
- **An interceptor that needs the cached body must walk the wrapper chain** (`WebUtils.getNativeRequest(request,
  RepeatableRequestWrapper.class)`): the request-log filter wraps the caching wrapper again, so `instanceof` misses it
  (broke API signatures and the repeat-submit fingerprint).
- **Test the assembled chain, not one filter**: the 10-08 request-log IP fix passed its unit test while
  `RequestContextEnricher` overwrote the result with the naive header value in the running app (a forged
  `X-Forwarded-For` was still logged). Resolve such values once and test through the application
  (`ClientIpIntegrationTest`).
- **A "cannot decrypt" error code is an oracle**: with PKCS#1 v1.5 it enables padding attacks. The login answered
  10106 for undecryptable passwords; it now answers like a wrong password (and uses RSA-OAEP). The server must also
  publish the public key — it did not, so no client could log in to prod.
- **sa-token 1.46 only rebuilds whitelisted types from a Redis session** (Jackson default typing behind a validator):
  the admin login answered 10132 right after writing its own `SystemLoginUser`. Types kept in a session go into
  `META-INF/satoken/sa-json-type.list` (infrastructure). The failure only shows in a test that logs in over HTTP.
- **A repository method that returns an entity type in a `@NullMarked` package never returns null** — Spring Data
  throws `EmptyResultDataAccessException: Result must not be null`. `SysUserRepository.findByUsername` does this, so
  a login with an unknown account was a 500 on server-web (fixed 2026-12-16: the finders return `Optional`).

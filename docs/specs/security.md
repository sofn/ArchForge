# Security

Applies to both `server-admin` and `server-web`.

## sa-token

Auth is **sa-token**, not Spring Security JWT.

| Realm | Util | Server | Client |
|-------|------|--------|--------|
| Admin | `StpAdminUtil` | :8080 | ArchForgeAdmin |
| Web | `StpWebUtil` | :8081 | ArchForgeWeb |

- Header: `Authorization: Bearer <token>` when `tokenName` is `Authorization`.
- Admin stores token in cookie `authorized-token` + localStorage `user-info`.
- Web stores `token`, `tokenName`, `refreshToken` in cookies (and localStorage mirror).
- Tokens from one realm must not be sent to the other.

Login / refresh endpoints are public. Everything else requires login unless explicitly opened.

## SaCheckPermission / role

What an admin account may do is decided by the permissions of its role, handler by handler. Every admin handler
carries its own **permission annotation**; no controller is gated on the super-admin role (that gate made roles, the
permission matrix and data scope unable to grant anything). `AdminPermissionCoverageTest` fails for a handler without
a permission and for a class-level `@SaCheckRole`; the only handlers without one are listed there (login, the
caller's own profile and routes). `RolePermissionIntegrationTest` logs in with a role that holds one permission.

The task module seeds its own `task:*` menu and button rows (`db/migration/task/V2__task_menu.sql`), so a role can be
granted them like any other permission.

```java
@SaCheckPermission(value = "system:user:add", type = StpAdminUtil.TYPE)
```

Permission strings come from `sys_menu.permission` and must match Admin `v-perms` / `hasPerms()`.

- New mutating admin APIs need a permission (or an explicit documented exemption).
- Do not invent permission codes in the frontend only.
- **Every metadata runtime handler carries `@MetaTablePermission` and runs in the Admin realm.** Its aspect checks
  `<tableCode>:list|add|edit|remove|import|export` before the handler; definition detail uses `list`. Import and add
  are separate grants. The catalog requires login and filters readable enabled definitions before pagination.
  Platform `*` still works. Global `meta-table:*` permissions authorize the designer and do not grant runtime data
  access. `MetaTablePermissionCoverageTest` exhaustively checks the action and first tableCode argument for every
  runtime handler; `AdminPermissionCoverageTest` also requires the runtime authorizer and Admin login.
- Designer handlers retain static `@SaCheckPermission("meta-table:…")` and the designer switch. Management reads
  use `POST /admin/meta-table/designer/list` and `GET /admin/meta-table/{tableCode}/definition`, with `meta-table:list`;
  they include disabled definitions so an authorized designer can re-enable a table. Production runtime reads
  never need a designer service or expose disabled definitions. Runtime definition responses address tables/columns
  by code and leave metadata table/column IDs unset; column views are copied so pinned definitions stay intact.
- Do not pre-open login-free paths for endpoints that do not exist (`/admin/auth/register` was one); the list is
  `AdminSaTokenConfig.PUBLIC_PATHS` and `AdminPublicPathConsistencyTest` checks it against the controller.

Auth failures: HTTP 401 / 403 ProblemDetail (`AdminAuthExceptionHandler`).

## RateLimit

`@RateLimit` (Redis + Lua) on sensitive public endpoints.

```java
@RateLimit(key = "login", time = 60, maxCount = 10, limitType = RateLimit.LimitType.IP)
```

| `LimitType` | Key |
|-------------|-----|
| `GLOBAL` | method |
| `IP` | client IP |
| `USER` | login id |

Required on login, register, verification-code, password-reset — `WebAuthRateLimitCoverageTest` fails when one of
them loses the annotation. A verification code also dies after five wrong guesses (`VerificationCodeService.verify`),
and it is never written to a log.

An unknown, disabled or role-less account answers exactly like a wrong password on both servers (same status, same
body) — the login must not tell whether an account exists. Exceeded → `SystemErrorCode.E_RATE_LIMIT_EXCEEDED`.

## XssFilter

Incoming HTML/script in query/header values is escaped (`<` / `>` only). Do not encode parentheses or apostrophes.

- Admin rich text and C-end Markdown are stored, not executed as HTML, unless explicitly sanitized on render.
- Never persist raw `<script>` from user input.
- C-end uploads (`POST /web/file/upload`) must reuse shared `FileUploadValidator`, reject SVG/HTML, rate-limit, and serve non-bitmap files as `attachment`.

## CORS

Configured per server (`AdminCorsConfig` and the web equivalent):

- Dev may use origin patterns.
- **Prod forbids `allowedOrigins: *`** when credentials are on. Set explicit origins in env (`arch-forge.cors.allowed-origins`).
- Prefer the global CORS filter over scattering `@CrossOrigin` on controllers.

## Secrets and env

Do **not** commit secrets. Use environment / profile files:

| Kind | Examples |
|------|----------|
| DB | `SPRING_DATASOURCE_*`, Flyway URL |
| Redis | Redis host / password |
| Object storage | S3/RustFS keys |
| Mail | SMTP credentials (C-end verification codes) |
| CORS | production origin list |
| Tokens | sa-token timeout / cookie flags |

Local templates stay as `.env.example` / `application-*.yaml.example`. Production values come from the environment, never from git.

Production must inject `ARCH_FORGE_RSA_PRIVATE_KEY`, `DB_PASSWORD` and `REDIS_PASSWORD` (the prod compose starts Redis
with `--requirepass` and both apps read `spring.data.redis.password`). Missing RSA in `prod` fails fast at startup. Docker Compose files require `${DB_PASSWORD:?…}` with no baked-in default. There is no JWT signing key: auth is sa-token (opaque tokens in Redis), so `JWT_SECRET` / `arch-forge.jwt.*` were removed as dead configuration.

## Actuator

Keep the exposure allow-list small.

| Profile | `management.endpoints.web.exposure.include` | Port |
|---------|-----------------------------------------------|------|
| admin / web default (dev) | `health,info,metrics,prometheus` | business port |
| admin / web `staging`, `prod` | `health,info,prometheus` | **separate management port** (`MANAGEMENT_SERVER_PORT`; admin `8089`, web `8091`), not published, not behind the frontend `/api` proxy |

Probes for orchestrators are `/livez` and `/readyz` on the business port (no login). Prometheus scrapes the
management port over the internal observability network.

Do not expose `env`, `beans`, `heapdump`, or `mappings` without an explicit Spec change.

## Dynamic SQL (meta-table)

The meta-table designer is an entry point that executes DDL, so every value that reaches SQL is validated *and*
rendered strictly — validation alone is not trusted:

- **Column default values** are rendered by `ColumnTypeResolver.formatDefaultValue`: quoted branches double the
  single quote; unquoted branches (INTEGER/DECIMAL/FILE/IMAGE/REFERENCE and numeric/boolean array elements) are
  parsed as the target type and re-printed canonically, anything else throws. The validator rejects the same inputs
  before anything is stored.
- **REFERENCE display expressions** follow a whitelist grammar (`DisplayExpression`): `ref.<column>[::text]`,
  `'string literals'`, joined with `||`. No functions, operators, parentheses, comments or sub-queries. Validation
  and runtime rendering share the one parser; a stored expression that does not parse degrades to the raw reference
  value and logs a warning instead of being executed.
- **Physical table name = prefix + code**, validated as a whole (`SqlIdentifier.validatePhysicalTableName`): the prefix
  is `[a-z][a-z0-9_]{0,31}`, the result may not start with `sys_ qrtz_ pg_ sql_ information_schema_ flyway_`, and an
  empty prefix (adopted tables) may not start with `meta_`. `create` refuses a name that already exists
  (`META_PHYSICAL_TABLE_EXISTS`) — adoption is the import flow's job — and `delete` re-validates before `DROP`.
- **REFERENCE targets** must be the table itself or a registered meta table (`MetaTableValidator`); at runtime
  `ReferenceDisplayBuilder` never joins a platform table (`SqlIdentifier.isPlatformTableName`) and shows the raw value
  for such legacy definitions. Otherwise a display expression such as `ref.password` reads any platform column.

## Data scope

Row-level scope exists only inside a `@DataPermission` call (`DataScopeAspect` → `DataScopeContextHolder`). It fails
closed: a call whose user cannot be resolved gets ONLY_SELF without a user id — no rows. Without the annotation the
meta-table filter sees no scope and returns every row, so `MetaTableDataScopeCoverageTest` requires it on every
`MetaTableController` handler. Generated module controllers check their `<tableCode>:*` permissions (seeded by the
generated menu SQL) and run export/import under `@DataPermission`.

## Redis value serialization

`GenericJacksonJsonRedisSerializer.enableUnsafeDefaultTyping()` lets whoever can write a Redis value pick the class
that is instantiated when it is read back. Use `RedisJsonSerializers.safeJson(extraPrefixes)` (redisson-starter): it
resolves only `com.lesofn.archforge.*`, collections, maps, numbers, strings, booleans, `java.time`, UUIDs and arrays;
application types are added through `arch-forge.cache.composite.allowed-type-prefixes`.

## Capability scope and encrypted TOTP storage

The unused ApiSign package and AESEncrypter helper are removed by the approved product decision in
[ADR-0025](../adr/0025-remove-unused-capabilities-and-department-naming.md). There is no platform API-signing or
AES_KEY configuration. Applications that expose third-party signed APIs or encrypt their own fields must define
and exercise that capability explicitly. Data produced by the historical built-in encryption key must be treated
as plaintext and migrated outside the removed helper.

Admin TOTP uses independent standard AES-GCM storage, a random nonce for each encryption and userId as associated
data. Enabling ADMIN_TOTP_ENABLED requires a Base64-encoded 256-bit TOTP_MASTER_KEY at startup. Recovery codes are
returned once and stored only as hashes. TOTP request/response payloads are omitted from request logging.

## Request log

`arch-forge.request-log.mask-fields` are key *fragments* — a key containing one is masked (`token` ⇒ `accessToken`,
`refresh_token`, …). `staging` / `prod` do not log request or response bodies at all.

## Client IP

The client IP is resolved once per request, by the request filter, with the rate limiter's rule
(`IpUtil.getClientIp`): forwarding headers count only when the peer is listed in `arch-forge.security.trusted-proxies`,
and then the client is the right-most `X-Forwarded-For` entry that is not a trusted proxy; otherwise it is the peer
address. The request log, the operation and login logs and the online-user list all read that value
(`ScopedValueContext.getClientIp()`) — never the headers. `ClientIpIntegrationTest` checks it through the assembled
application with a forged header. Clearing an audit log needs `monitor:operlog:remove` / `monitor:logininfor:remove`.

`trusted-proxies` takes single addresses and CIDR networks. Every shipped shape sets it through `TRUSTED_PROXIES`
(prod / staging profiles; compose defaults to Docker's `172.16.0.0/12`, all-in-one to loopback) — without it every
client behind the proxy shares one address, one login limit and one audit IP. An empty list outside dev/test logs a
warning at start; `TrustedProxyDeploymentTest` keeps the profiles and compose files in step.

## Request body size

JSON bodies are buffered whole, before authentication (request log, repeat-submit). A body larger than
`arch-forge.security.max-json-body-bytes` (default 2 MiB) is refused with 413 and never read.

## Login password

The admin login form encrypts the password with RSA-OAEP / SHA-256 (browser WebCrypto) for the public key that
`GET /admin/auth/getConfig` returns as `rsaPublicKey` — derived from `arch-forge.rsa-private-key`. In prod and staging
a password the server cannot decrypt is answered as a wrong password (10101) and counts towards the lockout, so the
response does not reveal which ciphertexts are well-formed. Dev and test profiles fall back to the password as sent.
Without a secure context (plain HTTP on a non-localhost host) the browser has no WebCrypto and sends the password as
typed — prod and staging must be served over HTTPS.

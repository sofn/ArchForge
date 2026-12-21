# Breaking changes

Read the entry for the area you are about to touch. Newest first. Each entry links its record.

## Meta tables

- **Meta tables are addressed by `tableCode`**, never by database id: every
  `/admin/meta-table/{tableCode}` path, generated code, and the `copy` response
  (string). Old `?id=` admin links show a notice — [ADR-0008](adr/0008-meta-runtime-registry-tablecode-identity.md).
- **REFERENCE columns may only target the table itself or a registered meta table**; platform tables are never
  joined. **`@DataPermission` fails closed** (no resolvable user = no rows). Generated controllers check
  `<tableCode>:*` permissions — `docs/specs/security.md` (Dynamic SQL, Data scope).

## Auth and sessions

- **`AESEncrypter.getInstance()` is gone** — use `AESEncrypter.of(base64Key)` (AES-GCM, no built-in key).
- **The admin login password is RSA-OAEP / SHA-256** (WebCrypto `RSA-OAEP`), not PKCS#1 v1.5; clients take the key
  from `GET /admin/auth/getConfig` → `rsaPublicKey`. In prod an undecryptable password is a wrong password (10101).
- **`IpUtil.getRealIpAddr` is gone** — the request filter resolves the client IP once (trusted proxies only); read it
  with `ScopedValueContext.getClientIp()`. Clearing an audit log needs `monitor:operlog:remove` /
  `monitor:logininfor:remove`.
- **Spring Boot 4.2 / sa-token 1.46**: a type stored in a sa-token session must be listed in
  `META-INF/satoken/sa-json-type.list` (infrastructure lists `BaseLoginUser`, `RoleInfo`, `LoginInfo`), otherwise the
  session cannot be read back (admin login answered 10132).
- **`sys_user.username` and `email` are unique** (Flyway V29, soft-deleted rows included). V29 stops on existing
  duplicates and names them; create / rename answer `ACCOUNT_EXISTS`. The user finders return `Optional`.
- **An unknown account answers like a wrong password** (admin: 10101, no longer 10132; web: no longer HTTP 500).
- **`GET /web/operation-logs` returns the caller's own entries only**, never the back office's.
- **Admin controllers are no longer gated on the `ADMIN` role**: each handler's `@SaCheckPermission` decides, so a
  role's permissions and data scope take effect. A new handler without a permission fails
  `AdminPermissionCoverageTest`.
- **A password change or reset ends every session of that user** (both realms, refresh tokens included —
  `UserSessionRevoker`); `POST /web/user/change-password` therefore logs the caller out too.
- **`/admin/idempotent/token` and `/web/idempotent/token` now require an authenticated session** and are rate-limited
  (30/min per user).
- **`ApiSignInterceptor` verifies HMAC before claiming the nonce** and binds HTTP method + URI (+ query string) into the
  signed payload (`METHOD\nTARGET\nAPP_KEY\nTIMESTAMP\nNONCE\nBODY`).
- **`staging` rejects plaintext admin login password fallback**, matching `prod` (10101 on undecryptable ciphertext).

## Deployment and configuration

- **staging/prod actuator is on a management port** (admin 8089, web 8091);
  probes are `/livez` and `/readyz` on the business port — [ADR-0009](adr/0009-actuator-management-port-and-sql-hardening.md).
- **`archforge init` without `--write` is a pure dry-run**; `JWT_SECRET` / `arch-forge.jwt.*` no longer exist,
  and `init` no longer generates `AES_KEY` (nothing reads it — see `docs/specs/security.md`).
- **`docker-compose.prod.yml` requires** `ARCH_FORGE_RSA_PRIVATE_KEY`, `CORS_ALLOWED_ORIGINS`, `WEB_PUBLIC_URL`
  (plus the DB/Redis passwords); `DeploymentArtifactsConsistencyTest` keeps compose and profiles in step.
  **staging now requires `REDIS_PASSWORD`** as well (Redis runs with `--requirepass`).
- **JSON bodies over `arch-forge.security.max-json-body-bytes` (2 MiB) get 413**; `TRUSTED_PROXIES` must name the
  reverse proxy (addresses or CIDR) — see `docs/specs/security.md`.
- **`arch-forge.scheduler.allowed-job-beans` empty means no bean is allowed** (it used to mean every bean).
  `DemoSchedulerJobBean` is restricted to `dev` / `test` profiles (`allowed-job-beans` defaults to empty in base
  `application.yaml`).

## Build and dependencies

- **Repositories are internal** (`<module>.internal.dao`) — other modules use `api` service methods;
  ArchUnit ARCH-015 / ARCH-102 enforce it ([ADR-0010](adr/0010-repositories-are-internal.md)).
  `MetaTableMigrationService` / `MetaTableMigrationExporter` are interfaces now (impls in `internal.service`).
- **`common.constant.Constants` is gone** (it was unused); `archforge-module-task` depends on infrastructure with
  `implementation`.
- **Redisson 4** no longer brings Jackson 2. Code that uses `com.fasterxml.jackson.*` declares it itself
  (infrastructure does, for sa-token; server-admin does, for db-scheduler's `JacksonSerializer`). The Redis password
  is set on `Config`, not `SingleServerConfig`.

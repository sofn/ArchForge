# Breaking changes

Read the entry for the area you are about to touch. Newest first. Each entry links its record.

## Meta tables

- **Automatic index backfill:** creation and evolution create BTREE indexes for ungrouped owner, department and
  REFERENCE fields even with the explicit index checkbox off; unchecking it retains the automatic index.
  Unchanged legacy tables are not rebuilt at startup. Identify those columns from their definitions and add a
  reviewed Flyway migration, for example `CREATE INDEX IF NOT EXISTS idx_meta_orders_owner_id ON meta_orders
  (owner_id);` (repeat for department/reference fields; respect PostgreSQL's 63-byte index-name limit).
  `archforge meta ddl` shows the effective indexes for self-created tables and skips managed tables, whose DDL
  remains with the owning module.

- **Upgrade ordering:** backend #26 must merge before #29 so V31/V32 are available before V33 reaches a retained
  database. The combined main artifact applies the migrations in order; standalone #29 artifacts are for
  disposable databases. See [Flyway ordering](specs/flyway.md). Ship the designer confirmation fix in
  [ArchForgeAdmin #7](https://github.com/sofn/ArchForgeAdmin/pull/7) before or together with backend #29: confirmed
  schema previews submit `force: true`.

- **Designer operations require `meta-table:design`.** Grant this permission to roles that manage definitions,
  inspect physical tables, or export migrations. Code generation retains `meta-table:generate`. Runtime row
  permissions and the old global `meta-table:list/add/edit/remove` grants do not authorize designer operations.

- **Deleting a managed table unregisters its definition and preserves the physical table and data.** Managed
  tables (empty `tablePrefix`) are read-only through generic data APIs by default; explicitly set `writeEnabled: true`
  only when bypassing the owning module's business rules is intended. Designer-created tables retain the row-count
  guard before physical deletion. Schema updates match omitted column IDs by `columnCode`; destructive changes
  require `force: true` after reviewing the schema preview.

- **File mode requires physical tables at startup.** Generate reviewed SQL with `./archforge meta ddl`, place it
  in a module's Flyway migration directory, and apply it before starting with `arch-forge.meta.source=file`.
  Missing physical tables now abort startup. Disabled definitions are unavailable to runtime data APIs.

- **Hidden fields are enforced by the server.** `hidden: true` removes values from lists and all exports and
  rejects writes, filtering, and sorting on those fields. Unknown row/filter keys now fail validation. Reference
  targets must be visible within the caller's data scope and not soft-deleted; REFERENCE codes are limited to
  55 characters to leave room for the `_display` suffix.

- **Data export defaults to CSV.** Pass `format=EXCEL` for the previous format. CSV uses raw enum values, boolean
  values, and reference IDs for re-import; numeric negatives remain unchanged. The optional `filters` query
  parameter accepts a JSON object with the same filters as the list endpoint. Failed export preparation returns
  the standard error response before download headers are committed; failed import batches roll back together.
  Unspecified string search modes use LIKE, with literal `%` and `_` escaped. Existing explicit search modes remain.

- **Runtime definitions remain readable when the designer is disabled.** `POST /admin/meta-table` and
  `GET /admin/meta-table/{tableCode}` now return enabled, nondeleted runtime definitions through the registry.
  Definition writes still require `arch-forge.designer.enabled=true`. The dedicated designer read paths are
  introduced by the subsequent production-meta authorization change.

- **Meta tables are addressed by `tableCode`**, never by database id: every
  `/admin/meta-table/{tableCode}` path, generated code, and the `copy` response
  (string). Old `?id=` admin links show a notice — [ADR-0008](adr/0008-meta-runtime-registry-tablecode-identity.md).
- **REFERENCE columns may only target the table itself or a registered meta table**; platform tables are never
  joined. **`@DataPermission` fails closed** (no resolvable user = no rows). Generated controllers check
  `<tableCode>:*` permissions — `docs/specs/security.md` (Dynamic SQL, Data scope).

## Example modules (task, cms)

- **`PUT /admin/task/update` and `PUT /admin/cms/article/update` require `version`** (the value the editor loaded).
  A stale version answers `TASK_VERSION_CONFLICT` / `ARTICLE_VERSION_CONFLICT` instead of overwriting
  ([ADR-0019](adr/0019-example-modules-task-reference-cms-tour.md)). `POST /admin/cms/article/{id}/publish` also
  requires `version`, so publishing a draft the author changed after review is rejected instead of leaking it.
- **Task reads and commands run inside the caller's data scope.** A role with "only self" or a department scope no
  longer sees, starts or edits tasks outside it; an unknown `uid` is refused (`TASK_OWNER_NOT_FOUND`).
- **`POST /web/articles` requires an idempotency token**: `GET /web/idempotent/token`, then send it as
  `X-Idempotent-Token`. A proxy in front of `server-web` must forward that header (the ArchForgeWeb BFF does).
- **`CmsArticle` and `Task` have no status setter.** Use `publish()` / `offline()` / `reject()` / `schedule()` and
  `start()` / `complete()` / `cancel()`. `CmsArticleService.update` takes the expected version.
- **`arch-forge.scheduler.allowed-job-beans` now defaults to `cmsScheduledPublishJob`** (was empty), and the job
  `cms-publish-due` is seeded running. A deployment that sets `ARCH_FORGE_SCHEDULER_ALLOWED_JOB_BEANS` itself must
  add `cmsScheduledPublishJob` to it, or pause that job — otherwise it fails once a minute.
- **`DataScopeSpecification` moved** to `com.lesofn.archforge.infrastructure.security.datascope` and is generic.
- **Existing tasks created with no owner (`uid = 0`) stay invisible to scoped roles** after the upgrade: task rows do
  not record their creator, so the migration cannot repair them. Use "修改" as an all-data admin to assign a real owner.
- **Both servers set `arch-forge.cache.composite.key-prefix: archforge`** and depend on the cache starter: the
  C-end reads a published article through the two-level cache and a write on either server evicts it on every
  node. Redis keys are `archforge:<cache>::<key>`; two deployments sharing one Redis must override the prefix.
- **`spring.datasource.dynamic.strict` is `false`** (was `true`): `GET /web/articles` and `GET /web/categories`
  carry `@DS("slave")` and fall back to the primary when no `slave` data source is configured. A misspelt data
  source name now falls back too instead of failing the request.

## Code generation and tooling

- **Generated modules use the ADR-0016 layout**: package `com.lesofn.archforge.<table>.api.*` / `.internal.*` (was
  `com.lesofn.archforge.generated.<table>.*`), and the default HTTP base path is `/admin/<table-code>` (was
  `/generated/<tableCode>`). Delete a module generated by an older version by hand before regenerating it — old and
  new classes would otherwise coexist on the same classpath and fail startup.
- **Codegen regeneration never deletes or rewrites migrations**: `--refresh` / HTTP `overwrite` rewrites only files
  unchanged since the last generation and reports edited/deleted files and existing `db/migration/*` files as
  `SKIPPED_MODIFIED`. Never rewrite an applied migration — add a new `V<n>__<what>.sql`. The admin generate response
  now includes `skippedFiles`.
- **`generate.tableId` CLI runner is gone** — use `archforge meta generate --table <tableCode> --apply` or the admin
  generate endpoint. `--base-package` must stay under `com.lesofn.archforge.`.
- **`archforge skills install` no longer appends a block to `CLAUDE.md` / `AGENTS.md`**: for `claude` it mirrors
  `.agents/{skills,agents,commands}` into `.claude/` (skipping existing user files) and `remove` deletes only files
  listed in its manifest.

## Web client and all-in-one image

- **ArchForgeWeb is a React SPA served by its own Node BFF** ([ADR-0018](adr/0018-web-client-spa-behind-node-bff.md)).
  Deployment variables are `API_BASE_URL` and `SITE_URL` (were `NEXT_PUBLIC_*`); `WEB_PUBLIC_URL` is
  `<site>/api/proxy`; the all-in-one image defaults `TRUSTED_PROXY_HOPS` to `1` (set `2` when another proxy
  terminates TLS in front of the container).
- **`/api/revalidate` and `REVALIDATE_SECRET` are removed**: the SPA has no on-demand revalidation webhook.
  Remove the webhook from the CMS or deployment configuration; calls to the old endpoint now return 404.
- **`archforge build` tags the web image `archforge-web-ui:<profile>`** (was `archforge-web:<profile>`) and
  builds it with ArchForgeWeb's own Dockerfile; the admin image stays `archforge-admin:<profile>`. `build --allinone`
  stages `apps/web/dist`, `dist-server` and `package.json` — `.next/standalone` is gone.
- **`TRUSTED_PROXY_HOPS` default changed**: `0` now trusts only the socket address (no forwarded headers). A
  deployment behind one proxy must set `TRUSTED_PROXY_HOPS=1`; the all-in-one image does this by default and needs
  `2` when another proxy terminates TLS in front of it, or all visitors share one rate-limit bucket. The BFF now
  sends `X-Forwarded-For`, so the backend's `TRUSTED_PROXIES` must include the BFF address (the all-in-one default
  `127.0.0.1,::1` already does).

## Auth and sessions

- **Admin refresh tokens now rotate in an indexed namespace.** Existing `refresh_token:*` tokens are rejected
  after upgrading; sign in again. Password changes revoke Admin and Web access and refresh tokens under a shared
  per-user distributed lock, so an in-flight refresh cannot issue a surviving replacement after revocation.
- **`POST /admin/user/change-password` changes only the logged-in account.** Send the old password, new password
  and confirmation with the same RSA-OAEP transport as admin login. A successful change signs out every session.
- **The registration parameter now takes effect.** C-end registration and registration-code mail require both
  `arch-forge.register.enabled` and `sys.account.registerUser=true`. Existing seed data sets the parameter to
  false; enable both to allow registration. A missing parameter preserves the deployment switch. Password-reset
  mail is independent of this registration policy.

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

- **Scheduler execution logs are retained for 30 days by default.** Set
  `arch-forge.scheduler.log-retention-days` to a positive number to choose the retention period. A daily
  cluster-coordinated task deletes logs strictly older than that boundary and does not log its own cleanup.

- **Admin container image now listens on port `8080` (non-root nginx) and is built from `ArchForgeAdmin/Dockerfile`**:
  the duplicate `docker/Dockerfile.frontend` is removed; `archforge build` and `scripts/{prod,staging}/deploy.sh` now
  build from `../ArchForgeAdmin/Dockerfile`, and `docker-compose.{prod,staging}.yml` map `"80:8080"`. Custom
  deployments (`docker run -p 80:80` or Kubernetes `Service` targeting port `80`) must switch their target port to
  `8080`.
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

## Shared generated pagination (0.1.0)

Task and newly generated module Java APIs now return `com.lesofn.archforge.common.api.dto.PageResponse<T>`.
The response JSON remains `list`, `total`, `pageSize`, `currentPage`. Replace imports of TaskPageResponse or
entity-specific `*PageResult` in Java callers. Regenerated TypeScript pages expose the generic PageResponse type.
Generation now uses internal typed QueryHelp criteria and applies row scope to lists, details and mutations.
Existing generated source refreshes preserve manual edits and applied migrations; review skipped file actions.

## Metadata runtime permissions (0.1.0)

Grant each runtime table's `<tableCode>:list`, `:add`, `:edit`, `:remove`, `:import`, `:export` permissions through
its menus/role assignment. Existing global `meta-table:*` data grants no longer authorize arbitrary runtime tables;
they remain designer management permissions. Import now requires `:import`, independently of `:add`.
The runtime catalog returns only enabled tables readable by the caller, and definition detail requires that table's
`:list`. Platform `*` remains supported. Give existing roles explicit table grants before upgrading runtime pages.

Developer management pages use `POST /admin/meta-table/designer/list` and `GET /admin/meta-table/{tableCode}/definition`
with `meta-table:list` and `arch-forge.designer.enabled=true`; these reads include disabled definitions for re-enabling.
The production runtime paths stay `/admin/meta-table` and `/admin/meta-table/{tableCode}` and remain enabled-only.
Runtime metadata IDs are unset; clients use tableCode and columnCode. The existing nullable response schema is retained.

## Bounded CLI writes and generator fingerprints (0.1.0)

`archforge meta generate` and `archforge db migrate --target all` now preview by default. Add `--apply` to write;
`db init` and `up` retain their explicit migration helper. Offline migration previews list local files and do not
claim database applied/pending state. MCP also requires a literal boolean `apply: true` for either write tool.

Generator fingerprints now retain Java literals, comments and token boundaries, with byte-exact comparison for
non-Java files. Version prefixes prevent legacy hashes from authorizing a later overwrite of a manual edit.
Refresh upgrades unchanged current files; older differing files remain `SKIPPED_MODIFIED`, including on repeated
refresh. Port required changes into those files by hand. Existing Flyway migrations remain untouched.

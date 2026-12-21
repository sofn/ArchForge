# AGENTS.md

## Git Commit Rules

- Do NOT append `Co-Authored-By` lines to commit messages.

## Workflow: Plan Before Execute

For every new requirement:

1. **Write a plan first** — create `.agents/changes/<date>-<topic>/` with
   `spec.md` + `tasks.md` (templates in `.agents/changes/_templates/`; workflow
   in `.agents/changes/README.md`)
2. **Wait for user review** — do NOT start implementation until approved
3. **Track progress** — update `tasks.md` status after each step
   (pending / in_progress / done)
4. **Verify each step** — per the per-edit verification protocol below
5. **Verify before push** — run `./gradlew :archforge-server-admin:bootRun`
   (or `bootJar` + `java -jar`) to confirm startup
6. **Evidence** — append `execution-log.md` entries with real commands and
   outputs; never claim "passed" without evidence

## Breaking Changes (recent)

Read before touching the affected area; each entry links the record.

- **Meta tables are addressed by `tableCode`**, never by database id: every
  `/admin/meta-table/{tableCode}` path, generated code, and the `copy` response
  (string). Old `?id=` admin links show a notice — [ADR-0008](docs/adr/0008-meta-runtime-registry-tablecode-identity.md).
- **staging/prod actuator is on a management port** (admin 8089, web 8091);
  probes are `/livez` and `/readyz` on the business port — [ADR-0009](docs/adr/0009-actuator-management-port-and-sql-hardening.md).
- **`AESEncrypter.getInstance()` is gone** — use `AESEncrypter.of(base64Key)` (AES-GCM, no built-in key).
- **`archforge init` without `--write` is a pure dry-run**; `JWT_SECRET` / `arch-forge.jwt.*` no longer exist,
  and `init` no longer generates `AES_KEY` (nothing reads it — see `docs/specs/security.md`).
- **REFERENCE columns may only target the table itself or a registered meta table**; platform tables are never
  joined. **`@DataPermission` fails closed** (no resolvable user = no rows). Generated controllers check
  `<tableCode>:*` permissions — `docs/specs/security.md` (Dynamic SQL, Data scope).
- **`docker-compose.prod.yml` requires** `ARCH_FORGE_RSA_PRIVATE_KEY`, `CORS_ALLOWED_ORIGINS`, `WEB_PUBLIC_URL`
  (plus the DB/Redis passwords); `DeploymentArtifactsConsistencyTest` keeps compose and profiles in step.
  **staging now requires `REDIS_PASSWORD`** as well (Redis runs with `--requirepass`).
- **Repositories are internal** (`<module>.internal.dao`) — other modules use `api` service methods;
  ArchUnit ARCH-015 / ARCH-102 enforce it ([ADR-0010](docs/adr/0010-repositories-are-internal.md)).
  `MetaTableMigrationService` / `MetaTableMigrationExporter` are interfaces now (impls in `internal.service`).
- **`common.constant.Constants` is gone** (it was unused); `archforge-module-task` depends on infrastructure with
  `implementation`.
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
- **JSON bodies over `arch-forge.security.max-json-body-bytes` (2 MiB) get 413**; `TRUSTED_PROXIES` must name the
  reverse proxy (addresses or CIDR) — see `docs/specs/security.md`.
- **`GET /web/operation-logs` returns the caller's own entries only**, never the back office's.
- **Admin controllers are no longer gated on the `ADMIN` role**: each handler's `@SaCheckPermission` decides, so a
  role's permissions and data scope take effect. A new handler without a permission fails
  `AdminPermissionCoverageTest`.
- **A password change or reset ends every session of that user** (both realms, refresh tokens included —
  `UserSessionRevoker`); `POST /web/user/change-password` therefore logs the caller out too.
- **`arch-forge.scheduler.allowed-job-beans` empty means no bean is allowed** (it used to mean every bean).
  `DemoSchedulerJobBean` is restricted to `dev` / `test` profiles (`allowed-job-beans` defaults to empty in base
  `application.yaml`).
- **`/admin/idempotent/token` and `/web/idempotent/token` now require an authenticated session** and are rate-limited
  (30/min per user).
- **`ApiSignInterceptor` verifies HMAC before claiming the nonce** and binds HTTP method + URI (+ query string) into the
  signed payload (`METHOD\nTARGET\nAPP_KEY\nTIMESTAMP\nNONCE\nBODY`).
- **`staging` rejects plaintext admin login password fallback**, matching `prod` (10101 on undecryptable ciphertext).
- **Redisson 4** no longer brings Jackson 2. Code that uses `com.fasterxml.jackson.*` declares it itself
  (infrastructure does, for sa-token; server-admin does, for db-scheduler's `JacksonSerializer`). The Redis password
  is set on `Config`, not `SingleServerConfig`.

## AI Asset Map

All AI-facing assets live in **`.agents/`** — the single canonical location.
Tool-specific configs are thin pointers only; never maintain two copies.
AI-facing files are written in **English**.

| Asset | Path |
|---|---|
| Skills (task-triggered deep knowledge) | `.agents/skills/<name>/` — index: `.agents/skills/index.yaml` |
| Commands (workflow prompts) | `.agents/commands/` — propose/apply/review/test/archive |
| Sub-agent personas | `.agents/agents/` — spec-reviewer, code-quality-reviewer |
| Memory | `.agents/memory/` — `decisions.md`, `preferences.md`, `pitfalls.md` index + `pitfalls/<topic>.md` |
| Topic knowledge | `.agents/knowledge/` — `index.md` one-liner index → `tech-*.md` |
| Change archives | `.agents/changes/<name>/` — spec/tasks/test-spec/execution-log/verification |

## Architecture Decisions

Structural decisions (module boundaries, persistence topology, new CI/analysis
gates, cross-module contracts) must be recorded in `docs/adr/` — see
`docs/adr/README.md` for when and how.

## Agent Loop Files

- Do NOT create or keep `.agent-loop/` inside this repository.
- Place agent-loop related files inside the owning `.agents/changes/<name>/`
  directory (or a sibling `.agents/` location), never in a top-level
  `.agent-loop/`.

## Static Analysis Layer (auto-enforced)

Five layers run automatically — you never invoke them separately:

- **Error Prone** (2.53.0) hooks into javac: every `compileJava` /
  `compileTestJava` is analyzed for bug patterns. ERROR-severity findings
  fail the compile. See the wiring in the root `build.gradle.kts`
  (`net.ltgt.errorprone` 5.2.0); severity downgrades live there and must
  carry a reason.
- **Checkstyle** (14.5.0) gates style on the semantic side (import
  hygiene, naming, control-flow traps — formatting stays with Spotless).
  `checkstyleMain`/`checkstyleTest` run **before `test`** and as part of
  `check`/`build`. Config: `config/checkstyle/checkstyle.xml`,
  suppressions: `config/checkstyle/checkstyle-suppressions.xml`
  (tests keep snake_case method names by convention).
- **SpotBugs** (4.10.5) scans bytecode after compilation: NP (null deref),
  RV (ignored return values), DL (String locks), resource leaks and more fail
  `spotbugsMain`/`spotbugsTest` (part of `check`). Exclusions live in
  `config/spotbugs/spotbugs-exclude.xml` (main) and `spotbugs-exclude-test.xml`
  (test — mirrors the main ruleset plus test allowances); every entry needs a
  reason. **NullAway** (0.14.4) extends Error Prone with null-safety analysis
  over the jspecify `@NullMarked` base — enforced at ERROR severity on all
  source sets; any nullness violation fails the compile.
- **Forbidden APIs** (3.11) bans by signature: `System.out/err` (cli and test
  sources exempt — MCP stdio / debug prints), `Runtime.exec`, `Thread.sleep`,
  `java.util.Date/Calendar/SimpleDateFormat`, internal JDK APIs. Rules:
  `config/forbiddenapis/forbidden-signatures.txt` (+ test variant).
- **OWASP Dependency Check** (13.0.0) scans the runtime classpath for CVEs
  (transitives included) via `./gradlew dependencyCheckAnalyze` — a dedicated
  CI job keyed by the `OWASP_NVD_API_KEY` secret, with OSS Index as the
  anonymous secondary source. Not wired into `check` (NVD sync is heavy).
- **Spotless** rewrites formatting via `spotlessApply`; `spotlessCheck`
  fails the build on unformatted code.

### Anti-bypass rules (MANDATORY)

The gates above are only as strong as their resistance to being silenced.
Forbidden without an ADR (`docs/adr/`) plus explicit human approval:

- Skipping or deleting failing tests (`@Disabled`, `@Ignore`,
  `spock.lang.Ignore*` — bytecode-banned via `forbiddenApisTest`)
- `git commit --no-verify` / bypassing pre-commit or CI hooks
- Lowering thresholds (coverage floors, checkstyle/spotbugs exclusions,
  error-prone downgrades) or editing `config/*/suppressions`/`excludes`
  to accommodate bad code
- Modifying ArchUnit/architecture rules to fit a violation
- Adding `continue-on-error`, retry-until-green loops, or equivalent
  mechanisms in CI to mask a failure

`spock.lang.PendingFeature` stays legal — it is self-verifying (the build
fails once the feature starts passing). Everything else that converts a
red gate into a green one without fixing the cause is a violation.

## Per-Edit Verification Protocol (MANDATORY for AI agents)

Every code edit must be verified BEFORE moving on — "configured" is not
"working", and a compile alone is not a pass:

1. **After editing main code in module M** (e.g. M = archforge-server-admin):
   `./gradlew :M:compileJava :M:checkstyleMain`
   (compileJava includes Error Prone; checkstyleMain is the style gate)
2. **After editing tests in module M**:
   `./gradlew :M:compileTestJava :M:checkstyleTest`
3. **After behavioral changes**: run the affected tests —
   `./gradlew :M:test --tests '*FooTest*'` (checkstyle gates test automatically).
4. **After bytecode-level edits** (or any doubt): add `spotbugsMain` for the
   module to the targeted command above.
5. **Dependency changes**: `./gradlew dependencyCheckAnalyze` locally (needs
   network; NVD data sync requires the API key in CI) — or rely on the CI job.
6. **Before claiming the task complete**:
   `./gradlew spotlessApply compileJava compileTestJava checkstyleMain checkstyleTest forbiddenApisMain spotbugsMain`
   then the targeted tests. For the full gate including all tests:
   `./gradlew build` — or the single agent-facing entry **`./gradlew verify`**
   (runs every gate across all modules and prints a PASS banner; Docker-less
   environments: `./gradlew verify -PexcludeTags=slow` skips the container-backed
   tests and the coverage floors — CI runs the full suite and enforces both, ADR-0014).
7. **Never batch unverified edits** — fix loop violations immediately while
   the context is small; do not park them for a "final pass".

Known sandbox caveat: the full `build`/`verify` needs Docker (Testcontainers). Without Docker,
`./gradlew verify -PexcludeTags=slow` must be green before you claim a task complete; the full
suite and the coverage floors are CI's verdict.

## Verification Checklist

Before claiming work is complete:

- [ ] `./gradlew build` passes (includes spotless + checkstyle + all tests)
- [ ] `./gradlew :archforge-server-admin:bootRun` starts without errors
- [ ] No new Error Prone warnings introduced beyond the pre-existing baseline
- [ ] Plan file updated with final status
- [ ] New L3 (`archforge-builtin/`) modules: the PR description must justify it
  as an organizational capability and link the review outcome
  (`docs/specs/module-governance.md`)

## Project Context

This repository is part of the **ArchForge multi-repository project** (three
independent Git repositories, cloned side by side, no submodules). For the
machine-readable project map, read `repos.yaml` first.

```
archforge/
├── ArchForge/          # backend + contracts (this repo)
│   ├── spec/           # openapi.yaml, enums.yaml, schemas/
│   ├── docs/specs/     # API / naming / error-code / security standards
│   ├── docs/architecture.md
│   └── .agents/        # canonical AI assets (skills, memory, changes, …)
├── ArchForgeWeb/       # C-end web client (Next.js)  — consumes server-web :8081
└── ArchForgeAdmin/     # admin client (vue-pure-admin) — consumes server-admin :8080
```

- **This repo owns the contract**: `spec/openapi.yaml` (OpenAPI 3.1) and
  `spec/enums.yaml`. `spec/schemas/` holds JSON Schema 2020-12 definitions.
  The old `ArchForgeSpec` repository is retired — its contents live here now.
- Canonical backend standard:
  `.agents/skills/archforge-project-standard/standard.md`
  (pointer: `docs/specs/backend-standard.md`).
- Cross-repository behavior: read `repos.yaml`, then `docs/architecture.md`
  before changing anything that affects the Web / Admin clients or the contract.
- Do not modify another repository unless explicitly required.
- This repo exposes two applications: `server-admin` (port 8080) and
  `server-web` (port 8081).
- **Do not invent deleted APIs**: `/system/menu` and `/system/role` no longer
  exist (see `repos.yaml` → `contract.deleted_paths`).
- **Contract sync rule**: `spec/openapi.yaml` is a **generated snapshot** —
  never hand-edit it. After backend API changes (paths, parameters,
  request/response schemas, auth) run `./gradlew generateOpenApi` and commit
  the regenerated file in the same change. The task merges live springdoc
  exports from server-admin and server-web; CI regenerates and fails on diff.
- **Module governance**: L4 business domains are flat `archforge-module-*`
  at repo root, **assembled into server-admin by default** — see
  `docs/specs/module-governance.md`. There is exactly **one**
  EntityManagerFactory + one TransactionManager (`common.persistence.JpaConfig`);
  never add a per-module `*DbConfig`, a second EMF, a `GroupDataSourceProxy`,
  or `hibernate.hbm2ddl.auto=update` — schema belongs to Flyway
  (`db/migration/<module>/` inside the module jar).
- **Scheduler is db-scheduler**, not Quartz. HTTP lives at `/admin/scheduler-job`.
  Do not reintroduce `/quartz` or document `sys_quartz_job` / `QuartzReflectionJob`
  as current. See `.agents/skills/archforge-project-standard/standard.md` §3.8.

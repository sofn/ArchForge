<div align="center">
  <h1>ArchForge</h1>
  <p><strong>Backend for the ArchForge platform — Spring Boot 4 + JDK 25 + sa-token</strong></p>
  <p>
    <a href="https://archforge.lesofn.com">Documentation</a> ·
    <a href="./README.zh-CN.md">中文</a>
  </p>
  <p>
    <img src="https://img.shields.io/badge/Java-25-blue?logo=openjdk" alt="Java 25" />
    <img src="https://img.shields.io/badge/Spring%20Boot-4.2.0-green?logo=springboot" alt="Spring Boot 4.2" />
    <img src="https://img.shields.io/badge/Gradle-9.9.3-02303A?logo=gradle" alt="Gradle 9.9.3" />
    <img src="https://github.com/sofn/ArchForge/actions/workflows/ci.yml/badge.svg" alt="CI" />
    <img src="https://img.shields.io/badge/Auth-sa--token%201.46-red" alt="sa-token" />
    <img src="https://img.shields.io/badge/License-Apache%202.0-blue" alt="Apache 2.0" />
  </p>
</div>

---

## What is this repo?

This repository is the **backend** of the four-repo ArchForge project. It builds **two Spring Boot applications from one codebase**: the admin (`:8080`) API consumed by [ArchForgeAdmin](https://github.com/sofn/ArchForgeAdmin), and the C-end (`:8081`) API consumed by [ArchForgeWeb](https://github.com/sofn/ArchForgeWeb).

## ✨ Features

- **Two apps, one codebase** — `server-admin` (B-end, `{code,message,data}` envelope) and `server-web` (C-end, RFC 9457 ProblemDetail), each with its own sa-token realm
- **Contract-first** — `spec/openapi.yaml` owns OpenAPI 3.1 + enums in this repo; CI diffs the live spec against it and blocks breaking changes
- **Java 25 + virtual threads**, optional GraalVM native image (~100 ms start)
- **DDD modules** guarded by Spring Modulith verification and fail-fast ArchUnit rules
- **Meta-table engine** — low-code tables with schema evolution, code generation, and REFERENCE fields
- **ChatAI module** — bring your own LLM (OpenAI/Anthropic compatible); provider deltas stream incrementally over SSE with upstream cancellation on completion/error/disconnect, sessions are kept in Redis
- **Permission matrix, data scope, db-scheduler clustering, operation/login logs** out of the box
- **Developer CLI** — `./archforge` bootstraps env secrets, docker infra, DB backups, AI skills, MCP

## 🏛 Architecture

System context — the backend and its clients (four core repositories, plus the separate ArchForgeDemo deployment repository):

```mermaid
flowchart LR
  subgraph clients["Frontends"]
    A["ArchForgeAdmin<br/>Vue 3 · :8848"]
    W["ArchForgeWeb<br/>React SPA + Node BFF · :3000"]
  end
  subgraph backend["this repo — two Spring Boot apps"]
    SA["server-admin :8080<br/>B-end API"]
    SW["server-web :8081<br/>C-end API"]
    SPEC["spec/<br/>OpenAPI · enums · rules"]
  end
  PG[("PostgreSQL 17")]
  RD[("Redis 7")]

  A -->|"REST /api"| SA
  W -->|"REST + SSE"| SW
  SA --> PG & RD
  SW --> PG & RD
  SPEC -. "openapi.yaml (breaking-change CI gate)" .-> SA
  SPEC -. "generated TS types" .-> A
  SPEC -. "generated TS types" .-> W
```

Backend module layering — every Java module is prefixed with `archforge-`:

```mermaid
flowchart TD
  subgraph apps["Applications"]
    ADMIN["server-admin :8080"]
    WEB["server-web :8081"]
    CLI["cli · ./archforge + MCP"]
  end
  subgraph domain["Domain modules (bounded contexts)"]
    USER["builtin/admin-user<br/>users · roles · menus · dicts"]
    BLOG["module-cms<br/>articles · categories"]
    META["builtin/meta-runtime<br/>low-code tables"]
  end
  INFRA["infrastructure<br/>sa-token · redis · datasources · security"]
  subgraph common["Common kernels"]
    BASE["common-base"]
    ERR["common-error"]
    JPA["common-jpa"]
  end
  STARTERS["starters<br/>cache · lock · redisson · trace"]

  ADMIN --> domain & INFRA & STARTERS
  WEB --> domain & INFRA & STARTERS
  USER --> JPA
  BLOG --> JPA
  META --> JPA
  JPA --> BASE & ERR
```

Layering is enforced by tests: controllers never touch repositories, domain modules never depend on server packages, and every rule fails if it accidentally matches zero classes. See [`ArchitectureTest`](archforge-server-admin/src/test/java/com/lesofn/archforge/server/admin/architecture/ArchitectureTest.java).

The full story lives in the [architecture guide](https://archforge.lesofn.com/guide/architecture).

## Public demo and feedback

Try the [web demo](https://demo.lesofn.com) and [admin demo](https://admin-demo.lesofn.com).
Public accounts: `demo`, `demo.lead`, `demo.dev`, and `demo.market`; password: `demo123`.
Data resets daily; shared accounts have limited permissions and restricted account settings and uploads.
Report a reproducible problem or a use case through [GitHub issues](https://github.com/sofn/ArchForge/issues/new/choose).

## 🚀 Quick start

Prerequisites: **Java 25**, Docker.

```bash
git clone git@github.com:sofn/ArchForge.git && cd ArchForge
./archforge init --write            # .env secrets + postgres/redis containers + Flyway migrate

# Load .env into your shell, then start the admin app:
set -a; source .env; set +a         # Linux/macOS
# Windows cmd:  for /f "usebackq tokens=1,2 delims==" %a in (".env") do set "%a=%b"
# Windows pwsh: Get-Content .env | ? { $_ -match '^([^#=]+)=(.*)$' } | % { [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2]) }
./gradlew :archforge-server-admin:bootRun
```

Default admin login is `admin / admin123` (captcha is on in `dev`). With `dev` demo data enabled,
`demo.lead`, `demo.dev` and `demo.market` copy the admin password once at startup — changing `admin`'s
password later does not change theirs; set `ARCH_FORGE_DEMO_DATA=false` on shared hosts. C-end API:

```bash
./gradlew :archforge-server-web:bootRun
```

## 🔐 Auth and security

- **sa-token 1.46.0**, not Spring Security JWT filters.
- Admin: `StpAdminUtil` + class-level `@SaCheckLogin` + write `@SaCheckPermission("resource:action")`.
- Web: `StpWebUtil` + `WebAuthInterceptor`, refresh-token flow with single-use rotation.
- Login rate limit: 5 requests / minute / IP (`@RateLimit`).
- XSS filter sanitizes query/header values and **skips multipart** uploads.
- Production must inject `DB_PASSWORD`, `ARCH_FORGE_RSA_PRIVATE_KEY`, and storage keys; missing RSA in `prod` fails fast.

## Capability scope

Metadata JSON/YAML uses `departmentColumn` for department row scope. Existing `tenantColumn` input remains
compatible; conflicting aliases are rejected and the database mapping is unchanged.

Unused API-signing and generic AES helpers are removed ([ADR-0025](docs/adr/0025-remove-unused-capabilities-and-department-naming.md)).
Admin TOTP uses its own standard encrypted storage. ChatAI is an example with incremental streaming and cancellation,
not a production conversational service. CMS read endpoints use the configured `slave` route with primary fallback;
integration tests record the active routing key and do not establish independent replicas, replication or failover.

## 📦 Modules

| Module | Purpose |
|--------|---------|
| `archforge-common/archforge-common-{base,error,jpa}` | shared kernels: utils, `ErrorCode` framework, JPA conventions |
| `archforge-builtin/archforge-admin-user` | users, roles, menus, depts, dicts (DDD) |
| `archforge-builtin/archforge-meta-runtime` | low-code table engine — runtime (definition model, dynamic CRUD, datascope) |
| `archforge-builtin/archforge-meta-designer` | low-code table engine — design-time only (codegen, DDL, import); never published |
| `archforge-module-cms` | articles, categories |
| `archforge-module-task` | task domain |
| `archforge-infrastructure` | sa-token config, Redis, dynamic datasources, security filters |
| `archforge-server-admin` | B-end application (`:8080`) |
| `archforge-server-web` | C-end application (`:8081`) |
| `archforge-starters/*` | cache / lock / redisson / trace / request-log starters |
| `archforge-cli` | `./archforge` developer CLI + MCP server |
| `archforge-dependencies` | version platform (BOM) |

Non-Gradle dirs stay unprefixed: `docker/`, `config/`, `scripts/`, `.agents/`.

## 🧪 Build, test, quality gates

```bash
./gradlew build                                    # spotless + compile + all tests
./gradlew test -Ptags=P0,contract                  # only tagged tests
./gradlew build -PexcludeTags=slow                 # skip container-backed integration tests
./gradlew jacocoAggregateReport                    # merged coverage report
```

What CI enforces on every PR ([ci.yml](.github/workflows/ci.yml)):

| Gate | Mechanism |
|------|-----------|
| Diff coverage ≥ 60% | `diff-cover` on the aggregated JaCoCo report |
| No breaking API changes | `oasdiff` live spec vs `spec/openapi.yaml` (on the target branch) |
| Error codes documented | `scripts/check-error-codes.py` vs `docs/specs/error-codes.md` |
| Frontend SDK in sync | `git diff --exit-code` after regenerating `schema.d.ts` (in Web/Admin repos) |
| Architecture rules | ArchUnit with `failOnEmptyShould=true` |

## 🛠 Developer CLI

```bash
./archforge --help
./archforge init --write          # one-time: .env secrets + deps + Flyway migrate
./archforge dev                   # local dev stack (detached; logs/ + run/*.pid)
./archforge up                    # containerized full stack
./archforge up -p allinone        # one container: nginx + both servers + web BFF
./archforge status | doctor       # what's running / env health check
./archforge db backup | db restore <file>
./archforge skills install claude
./archforge mcp                   # MCP stdio server
```

See [archforge-cli/README.md](archforge-cli/README.md) for the full command reference.

The `./archforge` wrapper rebuilds the CLI jar when sources changed and
fails fast if `java` is older than JDK 25.

Windows: run `archforge.bat` instead — same commands (`archforge --help`, `archforge init --write`, …). It builds the jar via `gradlew.bat` on first run and needs `java` on `PATH`.

## 📚 Tech stack

| Layer | Choice |
|-------|--------|
| Runtime | Java 25 (preview), Spring Boot **4.2.0**, Gradle **9.9.3** |
| Auth | sa-token **1.46.0** (`StpAdminUtil` / `StpWebUtil`) |
| Data | PostgreSQL 17, Flyway **12.11.0**, dynamic-datasource, Redis 7 |
| Observability | Micrometer + OpenTelemetry **1.68.0** |
| Storage | Local dir or AWS S3 SDK 2.60.x |
| Style | Spotless + Eclipse formatter, JSpecify `@NullMarked` |

Canonical conventions: `.agents/skills/archforge-project-standard/standard.md`.

## License

[Apache-2.0](./LICENSE)

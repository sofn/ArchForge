# Directory layout

## Backend module prefix

Gradle projects and directories use the `archforge-` prefix:

```
ArchForge/
├── archforge-common/
│   ├── archforge-common-base/
│   ├── archforge-common-error/
│   └── archforge-common-jpa/
├── archforge-builtin/
│   ├── archforge-admin-user/
│   ├── archforge-meta-runtime/
│   └── archforge-meta-designer/
├── archforge-module-cms/
├── archforge-module-task/
├── archforge-codegen-golden/   # generator output, committed and gated (ADR-0017) — not assembled anywhere
├── archforge-infrastructure/
├── archforge-server-admin/
├── archforge-server-web/
├── archforge-cli/
├── archforge-starters/
│   ├── archforge-cache-starter/
│   ├── archforge-lock-starter/
│   ├── archforge-redisson-starter/
│   ├── archforge-trace-starter/
│   └── archforge-request-log-starter/
├── archforge-dependencies/
├── spec/                   # OpenAPI + enums + JSON Schema — the HTTP contract
├── docs/
│   ├── architecture.md     # three-repo runtime map
│   ├── adr/                # architecture decision records (see docs/adr/README.md)
│   └── specs/              # CI-gated standards (paths, naming, security, …)
├── .agents/                # AI assets: skills/<name>/SKILL.md, agents/, commands/, memory/, changes/
├── config/                 # checkstyle / spotbugs / forbiddenapis / OWASP
├── docker/                 # compose infra (Postgres, Redis, …) — not prefixed
├── Makefile                # convenience wrappers around gradle / compose
├── repos.yaml              # machine-readable multi-repo map
└── scripts/
```

Do not add a new module without the prefix. Domain package names: hyphen → subpackage (`meta-table` → `com.lesofn.archforge.meta.table`).

## Admin frontend (`ArchForgeAdmin`)

```
src/
├── api/            # one file per backend resource (user.ts, system.ts, dict.ts)
├── views/          # pages: system/, monitor/, meta-table/, login/, ...
├── components/     # Re* shared components
├── store/modules/  # Pinia
├── router/
├── utils/          # http, auth
├── layout/
└── directives/     # v-perms, …
locales/
mock/
```

New business pages go under `src/views/<feature>/` with a matching `src/api/<feature>.ts`.

## Web frontend (`ArchForgeWeb`)

```
apps/web/
├── src/
│   ├── app/                 # App Router pages
│   ├── components/          # UI + Header / AuthProvider
│   └── lib/                 # api.ts, httpClient.ts
├── messages/                # en.json, zh.json
├── i18n/
├── e2e/
└── middleware.ts
```

New C-end routes are App Router folders under `apps/web/src/app/`. API calls stay in `src/lib/api.ts` (or a split module next to it), always hitting `/web/*` on :8081.

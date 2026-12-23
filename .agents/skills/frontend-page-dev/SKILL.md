---
name: frontend-page-dev
description: Use when adding a page or wiring a new API in ArchForgeAdmin (Vue, :8848) or ArchForgeWeb (React Router SPA + Node BFF, :3000) — which server to call, where pages and API wrappers live, auth and error shapes.
---

# Skill: frontend page development

Use when adding a page in ArchForgeAdmin or ArchForgeWeb.

## Which client?

| Repo | Port | Backend | Errors / envelope |
|------|------|---------|-------------------|
| ArchForgeAdmin | 8848 | `server-admin` :8080 via `/api` | `{code, message, data}` |
| ArchForgeWeb | 3000 | `server-web` :8081 via its Node BFF `/api/proxy` | ProblemDetail on errors |

Do not call the other server.

## Contract first

1. Read the contract at `spec/openapi.yaml` in the ArchForge repo (`../ArchForge/spec/openapi.yaml` from a client repo). If the endpoint is missing, stop and raise the change there — do not work around it client-side.
2. Shared enums come from `spec/enums.yaml` in the ArchForge repo (`../ArchForge/spec/enums.yaml`). Align Admin `menuType` with backend 1/2/3/4; buttons use `isButton`.

## Admin

- Page: `src/views/<feature>/`
- API: `src/api/<feature>.ts` using `http` (`baseURL: /api`)
- Auth header from `src/utils/auth`
- Permissions: `v-perms` / `hasPerms()` matching backend permission strings
- `pnpm dev` (8848), `pnpm verify` (`lint:check`, `typecheck`, `test`, `build`; add `--contract --audit` before PR)

## Web

- Read `../ArchForgeWeb/AGENTS.md` first; it is the canonical guide for the Web repository.
- Page: `apps/web/src/pages/<Name>Page.tsx`, registered in `apps/web/src/router.tsx`; path visibility goes in `apps/web/src/lib/routes.ts` (`PUBLIC_PATHS` / `PRIVATE_PATHS`).
- Data: API wrappers in `apps/web/src/lib/api/`, TanStack Query hooks in `apps/web/src/lib/query/hooks.ts`, typed `openapi-fetch` client in `apps/web/src/lib/http/client.ts` (same-origin `/api/proxy`).
- Server side: `apps/web/src/server/` is the Node HttpOnly BFF (cookies, CSP, proxy, per-request `<head>`); browser code must never import it.
- Auth cookies: `token`, `tokenName`, `refreshToken` are HttpOnly; the browser only sees the `hasSession` indicator. Never write credentials to browser storage.
- Localized links: build paths with `localePath(...)`; a literal `/…` link drops the locale prefix.
- Backend base: Node server `API_BASE_URL` (default `http://localhost:8081`); client calls stay on `/api/proxy`.
- On HTTP error, read ProblemDetail `detail` (or envelope `message`).
- `pnpm dev` (3000), `pnpm verify` (format, lint, typecheck, test + coverage, build, bundle size).

## Do not

- Invent deleted `/system/menu` or `/system/role` clients.
- Hard-code enum numbers that disagree with `enums.yaml`.
- Commit secrets or production API hosts.

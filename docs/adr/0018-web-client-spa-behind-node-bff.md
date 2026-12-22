# 0018 — Web client: React SPA behind its own Node BFF

Status: accepted (2026-12-22)

## Context

ArchForgeWeb was rewritten from Next.js to a Vite + React Router SPA served by a small
hand-written Node server (ADR-0012 keeps repositories separate; the rewrite landed in one commit
without a decision record). The browser still must never hold backend tokens, the backend API is
`server-web` on :8081, and crawlers/link previews need per-page metadata and real 404 statuses.
ArchForge (`BuildCommand`, `docker/allinone`) and the docs still assumed `.next/standalone`.

## Decision

1. **Rendering model:** accept the SPA and let the Node server write each public page's `<head>`
   (title, description, canonical, hreflang, Open Graph, JSON-LD) and the HTTP status (404 for a
   missing article or unknown path). Article bodies remain client-rendered. This is recorded as
   D-W1 in the 2026-12-22 L4 plan.
2. **Same-origin BFF:** the Node server owns HttpOnly cookies, CSRF/origin checks, per-client rate
   limits, the `/api/proxy/*` allowlist, nonce CSP and the upstream timeout. `TRUSTED_PROXY_HOPS=1`
   in the all-in-one image because nginx is the only reverse proxy; nginx overwrites
   `X-Forwarded-Host`.
3. **Packaging:** `archforge build --allinone` stages `apps/web/dist`, `apps/web/dist-server` and
   `apps/web/package.json` (`"type": "module"`) into `context/web/`; the s6 service `web` runs
   `node dist-server/server/index.js` on 127.0.0.1:3000. The standalone Web image builds from
   ArchForgeWeb's own `Dockerfile` and is tagged `archforge-web-ui:<profile>`.
4. **Uploaded files:** `WEB_PUBLIC_URL=<site>/api/proxy` routes file downloads through the BFF.

## Consequences

- Crawlers that do not execute JavaScript see title, description, cover and structured data, but
  not the article body. Search engines that execute JavaScript can index the body.
- Deployments behind a proxy must set `TRUSTED_PROXY_HOPS=1`; the default 0 trusts only the socket
  address. Split deployments must add the BFF address to the backend's `TRUSTED_PROXIES`.
- File downloads share the per-client API rate limit (120/min) and are not browser-cached; a
  higher-traffic deployment can serve `/web/file/` directly from nginx later.
- `archforge build` now produces `archforge-web-ui:<profile>` instead of `archforge-web:<profile>`.

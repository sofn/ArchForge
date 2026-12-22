# 0018. Web client: React SPA behind its own Node BFF

Date: 2026-12-22
Status: accepted

## Context

ArchForgeWeb was rewritten from Next.js to a Vite + React Router SPA served by a small hand-written Node server
(ADR-0012 keeps repositories separate; the rewrite landed in one commit without a decision record). The browser
still must never hold backend tokens, the backend API is `server-web` on :8081, and crawlers and link previews
need per-page metadata and real 404 statuses. ArchForge (`BuildCommand`, `docker/allinone`) and the docs still
assumed `.next/standalone`.

## Decision

1. **Rendering model:** accept the SPA and let the Node server write each public page's `<head>` (title,
   description, canonical, hreflang, Open Graph, JSON-LD) and the HTTP status (404 for a missing article or unknown
   path). Article bodies remain client-rendered: the page data comes from `server-web`, the server already owns the
   request, and writing the metadata there is enough for crawlers and link previews without a second server-side
   rendering path.
2. **Same-origin BFF:** the Node server owns HttpOnly cookies, CSRF/origin checks, per-client rate limits, the
   `/api/proxy/*` allowlist, nonce CSP and the upstream timeout. In the all-in-one image `TRUSTED_PROXY_HOPS`
   defaults to `1` because nginx is the first reverse proxy; set it to `2` when another proxy or load balancer
   terminates TLS in front of the container. nginx overwrites `X-Forwarded-Host` and passes an upstream
   `X-Forwarded-Proto` through.
3. **Packaging:** `archforge build --allinone` stages `apps/web/dist`, `apps/web/dist-server` and
   `apps/web/package.json` (`"type": "module"`) into `context/web/`; the s6 service `web` runs
   `node dist-server/server/index.js` on 127.0.0.1:3000. The standalone Web image builds from ArchForgeWeb's own
   `Dockerfile` and is tagged `archforge-web-ui:<profile>`.
4. **Uploaded files:** `WEB_PUBLIC_URL=<site>/api/proxy` routes file downloads through the BFF.

## Consequences

- Crawlers that do not execute JavaScript see title, description, cover and structured data, but not the article
  body. Search engines that execute JavaScript can index the body.
- Deployments behind a proxy must set `TRUSTED_PROXY_HOPS` to the number of proxy hops; the default 0 trusts only
  the socket address. The all-in-one image defaults to 1 and needs 2 with an outer proxy. Split deployments must add
  the BFF address to the backend's `TRUSTED_PROXIES`.
- File downloads share the per-client API rate limit (120/min) and are not browser-cached; a higher-traffic
  deployment can serve `/web/file/` directly from nginx later.
- `archforge build` now produces `archforge-web-ui:<profile>` instead of `archforge-web:<profile>`.

## Alternatives considered

- Stay on Next.js: the app needs only an SPA shell plus a same-origin credential proxy; the framework server added
  a second runtime, and its middleware/header pipeline made the dev-versus-production nonce CSP mismatch hard to
  control.
- Server-side rendering: article bodies are untrusted Markdown already rendered on the client; SSR would add a
  second render path for content crawlers do not need (the BFF writes the metadata and status) and widen the
  hydration and CSP surface.
- Static export with a separate credential service: no per-article 404 or metadata at the edge and a cross-origin
  cookie hop; the BFF must own the cookies on the site's own origin.

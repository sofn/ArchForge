# Spec: the theme script of ArchForgeWeb gets its CSP nonce

Date: 2026-12-17 · Status: done (pushed as ArchForgeWeb c073e2d) · Repository changed: `../ArchForgeWeb`

## Background & Goals

Seen on 2026-12-17 while re-running the browser tests against the production build (`next start`): every page logs
"Executing inline script violates the following Content Security Policy directive 'script-src 'self' 'nonce-…'
'strict-dynamic''" and the browser blocks the script. The owner asked to find the cause and fix it.

## Current State (verified)

- Reproduced on `/en`, `/en/articles`, `/en/login`, `/en/register`: four inline scripts per page, one without a
  nonce — it starts with `((a,b,c,d,e,f,g,h)=>{let i=document.documentElement,j=["light"…`, the no-flash script of
  `next-themes`.
- `apps/web/src/app/[locale]/layout.tsx:85` reads the nonce (`(await headers()).get("x-nonce")`) and never uses it:
  line 94 renders `<ThemeProvider>` without a prop.
- `apps/web/src/components/theme/ThemeProvider.tsx` accepts only `children`; it does not forward a nonce to
  `next-themes` (which has a `nonce` prop for exactly this).
- History: commit `eac1853` ("nonce CSP") added the `headers()` read and the comment "consumed by ThemeProvider",
  but did not touch `ThemeProvider.tsx` (last changed in `5996b38`). The wiring was never finished.
- Effect for users: the script that sets the theme class before first paint does not run, so a visitor with a dark
  preference sees the light page until React hydrates; and the console of every page shows a CSP error.
- Nothing tests it: CI (`.github/workflows/ci.yml`) runs lint, typecheck, unit tests and build — no browser test.
  ESLint does not flag the unused `nonce` constant.

## Scope

### In

1. `ThemeProvider` takes an optional `nonce` and passes it to `next-themes`; the layout passes the value it already
   reads.
2. Unit test (vitest, runs in CI): server-rendering `ThemeProvider` with a nonce puts that nonce on the inline script.
3. Browser test `e2e/csp.spec.ts`: on a page of the production build the response carries a CSP header, every inline
   script has a nonce, and the console shows no CSP violation.

### Out

- `next dev` not applying `middleware.ts` on Next 16.4.2 (no CSP header at all in dev; the Playwright `webServer`
  check never passes). The new browser test, like the existing four, therefore only runs against `next start`.
- The "known security vulnerability" notice of Next.js 16.4.2.
- Turning on an unused-variable lint rule for the whole repository.
- The backend.

## Data & API Changes

None. No contract change.

## Risks

- `next-themes` puts the nonce on the script during server rendering; on the client the attribute is empty (browsers
  hide nonces). `<html suppressHydrationWarning>` is already set; a hydration warning on the script element would be
  a finding to report, not to hide.
- Rollback: one commit in ArchForgeWeb.

## Open Questions

- [ ] Push straight to `main` of ArchForgeWeb (as done for ArchForge), or a `feature/…` branch with a PR? → owner

## HARD-GATE Confirmations

- [x] Contract-sync rule checked (no API involved)
- [x] No deleted-API resurrection
- [x] Verification matrix planned (tasks.md)

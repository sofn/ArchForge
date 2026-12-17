# Execution log: theme script CSP nonce (ArchForgeWeb)

## 2026-12-17 — implementation

**Root cause confirmation** (before any edit):
- `next-themes@0.4.6` has `nonce?: string` in `ThemeProviderProps` (`dist/index.d.ts:45`); its script renderer does
  `nonce: typeof window == "undefined" ? m : ""` — the nonce is emitted only during server rendering.
- The compiled layout already read `x-nonce` (`(await headers()).get("x-nonce") ?? void 0`) but rendered
  `<ThemeProvider>` without the prop; `ThemeProvider` had no nonce parameter at all. The wiring added in `eac1853`
  was never finished on the component side.

**T1 RED**: `pnpm vitest run src/components/theme/ThemeProvider.test.ts` → 1 failed: `expect(html).toContain('nonce="test-nonce"')` — no nonce attribute in the server-rendered output.
**T2 RED**: production build of the unmodified app + `next start` + `npx playwright test e2e/csp.spec.ts` → 1 failed:
exactly one inline script without a nonce, starting `((a,b,c,d,e,f,g,h)=>{let i=document.documentElement,j=["light","dark"]…`
(the next-themes no-flash script), matching the violation the browser console showed on 2026-12-16.

**Fix** (commit `c073e2d`): `ThemeProvider` accepts `nonce?: string` and passes it to `NextThemesProvider`;
`[locale]/layout.tsx` renders `<ThemeProvider nonce={nonce}>`. 2 lines of behavior, 4 files with tests.

**T1/T2 GREEN**: unit test passes; e2e spec passes against a fresh production build.

### False alarm during verification (worth remembering)

After the fix the e2e spec still failed and the served HTML had no nonce — because `pkill -f 'next start'` /
`pkill -f 'next-server'` in the same shell command matched the shell's own command line (the pattern text is part of
it) and killed the restart chain itself; port 3000 was still served by the pre-fix server (PID started 12:49).
Killing by exact PID and restarting showed the fixed output immediately. Lesson: never `pkill -f` a pattern that
appears in your own command line; kill by PID.

**Evidence after the real restart** (probe build, since reverted):
- `<script nonce="NGVlNmJlNDAt…">((a,b,c,d…` — the theme script carries the request nonce;
- `data-nonce-probe`/`data-csp-probe` proved `x-nonce` and `content-security-policy` both reach `headers()` in the
  layout (middleware request-header mutation propagates; Next.js nonces its own chunks from the same CSP header —
  within one response the CSP header nonce and all chunk nonces are identical).

**Gates** (root of ArchForgeWeb): `pnpm lint` exit 0, `pnpm typecheck` exit 0, `pnpm test` exit 0
(10 files, 29 tests — 28 existing + the new one), `pnpm build` exit 0.
One iteration needed: `react/no-children-prop` vs React 19 types — `createElement` cannot satisfy both in a node-env
test (types require `children` in props, the rule forbids it there, and `.ts` files cannot use JSX). Resolved with a
justified `eslint-disable-next-line` inside the test file; no config or convention change.

**Browser proof of the user-visible effect**: with `colorScheme: "dark"`, the SSR HTML `<html>` has only the font
classes; at DOMContentLoaded the class list already contains `dark` — the no-flash script now executes before
hydration instead of being blocked.

**Full e2e** against `next start` + server-web dev jar (e74695b9): 5/5 passed in 3.9s — home, articles, auth,
locale, csp. The auth spec needed a user; registered `e2e.csp` / userId 5 through the public API
(verification code read from dev Redis, same procedure as the 4.2-upgrade run) — one more row in the dev DB.

**Not in scope / not done**: the dev-mode middleware defect of Next 16.4.2 (the e2e suite still only works against
`next start`); the Next.js 16.4.2 security-vulnerability notice; `next-env.d.ts` regeneration churn (reverted, not
committed).

**Services**: started server-web dev jar (pid 918289) and `next start` on :3000 for the run — both stopped after
the push. `docker-postgres-1` / `docker-redis-1` were already running and are left as-is.

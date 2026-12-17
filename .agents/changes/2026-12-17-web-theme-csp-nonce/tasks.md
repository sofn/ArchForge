# Tasks: theme script CSP nonce (ArchForgeWeb)

| # | Task | Files | Verify | Status |
|---|------|-------|--------|--------|
| T1 | Failing unit test: `renderToString(createElement(ThemeProvider, { nonce: "test-nonce" }, …))` contains `<script nonce="test-nonce"` | `apps/web/src/components/theme/ThemeProvider.test.ts` (new) | `pnpm --filter @archforge/web test` → RED: no nonce attribute | pending |
| T2 | Failing browser test against `next start`: CSP header present, every inline script has a nonce, no CSP violation in the console | `apps/web/e2e/csp.spec.ts` (new) | `pnpm build && pnpm --filter @archforge/web start`, then `playwright test e2e/csp.spec.ts` → RED: one inline script without a nonce | pending |
| T3 | Fix: `ThemeProvider({ children, nonce }: { children: ReactNode; nonce?: string })` → `<NextThemesProvider … nonce={nonce}>`; layout renders `<ThemeProvider nonce={nonce}>` | `apps/web/src/components/theme/ThemeProvider.tsx`, `apps/web/src/app/[locale]/layout.tsx:94` | T1 and T2 GREEN | pending |
| T4 | Gates and full browser run | — | `pnpm lint && pnpm typecheck && pnpm test && pnpm build`; all five e2e specs against `next start` + server-web (dev jar); a dark-preference browser context has the `dark` class on `<html>` before hydration (JavaScript disabled for app chunks is not needed: check `document.documentElement.className` at `DOMContentLoaded`) | pending |
| T5 | Close-out | `execution-log.md` here; audit report follow-up list; commit in ArchForgeWeb (conventional commit, no Co-Authored-By), push as decided, watch its CI | CI green | pending |

Status values: `pending` / `in_progress` / `done` / `blocked(<reason>)`

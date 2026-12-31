# Error codes

Every business error implements `ErrorCode` and registers with `ErrorManager`.

## Formula

```
code = projectCode * 10000 + moduleCode * 100 + nodeNum
```

| Piece | Source | Notes |
|-------|--------|-------|
| `projectCode` | `ProjectModule.getProjectCode()` | `0` = system default; ArchForge modules use `1` |
| `moduleCode` | `ProjectModule.getModuleCode()` | Unique per bounded context |
| `nodeNum` | enum constant | Unique inside that module |

Duplicates fail at startup (`错误码重复`).

## Modules (`ArchForgeProjectModule`)

| Enum | projectCode | moduleCode | Typical codes |
|------|------------:|-----------:|---------------|
| System (`SystemProjectModule`) | 0 | 0 | `0` success, `1` system error, `12` param, `37` rate limit |
| `ADMIN_AUTH` | 1 | 1 | `10101+` login / token / captcha; idempotency/data-scope codes start at node `44` |
| `ADMIN_USER` | 1 | 2 | `10201+` user / dict |
| `TASK` | 1 | 3 | `10301+` |
| `META_TABLE` | 1 | 4 | `10401+` |
| `CMS` | 1 | 5 | `10501+` |
| `WEB_AUTH` | 1 | 6 | `10601+` |
| `CHAT_AI` | 1 | 7 | `10701+` |

`SecurityErrorCode` shares `ADMIN_AUTH` and starts `nodeNum` at `44` so it does not collide with `AdminAuthErrorCode`.

Account lifecycle/TOTP use Admin nodes 35–39: password change required (10135), unavailable TOTP (10136), invalid or
replayed factor (10137), invalid/expired challenge (10138), and password reauthentication required (10139).
Web lifecycle uses `WEB_AUTH` node 9 (10609); unchanged passwords use node 10 (10610).
Admin rejects an unchanged password as password-policy violation (10134).

### Modules with their own `ProjectModule`

A generated business module carries `<Entity>ProjectModule` instead of an `ArchForgeProjectModule` constant. Codes
1–49 are assigned by hand, 50–99 are the generator's default range (`--error-module-code` overrides it). Every such
module gets a row here; `scripts/check-error-codes.py` fails on a missing row, a duplicate, or a code above 99.

| Enum | projectCode | moduleCode | Typical codes |
|------|------------:|-----------:|---------------|
| `GoldenItemProjectModule` | 1 | 99 | generator golden module — never assembled |

## How to add a code

1. Put the enum in `api/errors/` of the owning module.
2. Register `ErrorManager.register(ArchForgeProjectModule.X, this)` in the constructor.
3. Throw a `BaseRuntimeException` subclass from that module.
4. Do not reuse another module's `nodeNum` space.
5. Surfaces: admin envelope `code`; web ProblemDetail property `code`.

New bounded contexts get a new `ArchForgeProjectModule` entry **before** the first error enum.

---
name: backend-api-design
description: Use when adding or changing an HTTP endpoint in ArchForge (server-admin /admin/* or server-web /web/*) — path prefix, request/response types, permission annotations, error codes, and regenerating spec/openapi.yaml.
---

# Skill: backend API design

Use when adding or changing HTTP APIs in `ArchForge`.

## Before coding

1. Read [`docs/architecture.md`](../../../docs/architecture.md) and
   [`docs/specs/api-path.md`](../../../docs/specs/api-path.md).
2. Decide the server: admin `:8080` or web `:8081`.
3. Put the path under `/admin/*` or `/web/*`. Never add `/system/menu` or `/system/role`.

## Shape

- Controller: thin, constructor-injected. It calls a service, never a repository (ARCH-004).
- Request / Response types (`XxxCreateRequest`, `XxxDetailResponse`) — no new `*DTO` (ARCH-010).
- Admin auth: every handler carries its own
  `@SaCheckPermission(value = "<resource>:<action>", type = StpAdminUtil.TYPE)`. A handler without one fails
  `AdminPermissionCoverageTest`; a class-level `@SaCheckRole` fails it too.
- Web auth: the `StpWebUtil` realm. Login, register, verification-code and password-reset need `@RateLimit`
  (`WebAuthRateLimitCoverageTest`).
- Errors: module `ErrorCode` + exception. See [`docs/specs/error-codes.md`](../../../docs/specs/error-codes.md).
- Admin success: envelope `{code, message, data}`. Web errors: ProblemDetail
  ([`docs/specs/api-response.md`](../../../docs/specs/api-response.md)).

## After coding

- Regenerate the contract: `./gradlew generateOpenApi`, and commit `spec/openapi.yaml` in the same change. Never
  hand-edit it — CI regenerates it and fails on any difference.
- Enum value changed? Update [`spec/enums.yaml`](../../../spec/enums.yaml) and the frontend
  ([`enum-sync.md`](../../../docs/specs/enum-sync.md)).
- Do not edit Admin or Web unless the task explicitly spans repos
  ([`cross-module-change`](../cross-module-change/SKILL.md)).

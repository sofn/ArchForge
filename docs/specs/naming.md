# Naming

## Domain module layout

Every domain module (`admin-user`, `module-cms`, `meta-table`) has exactly two
top-level packages — `api` (published contract, `@NamedInterface` per
package) and `internal` (implementation). See
[ADR-0001](../adr/0001-api-internal-layout.md).

## Services

- A service another module or a server consumes: interface in `api.service`, implementation in `internal.service`
  ([ADR-0005](../adr/0005-service-placement.md)). A service only its own module uses stays a class in
  `internal.service` ([ADR-0016](../adr/0016-l4-modules-are-self-contained.md)).
- Repositories: `internal.dao`, named `*Repository` ([ADR-0010](../adr/0010-repositories-are-internal.md), ARCH-015).
- `Sys*` in a class name means "maps to a `sys_*` table", not "system module
  HTTP path". `SysUserService` is the JPA-facing service over `sys_user`.
- Controllers stay thin: they talk to `api.service` interfaces (or web-layer
  assemblers in `server-admin`), never to `internal.*` classes — Modulith
  enforces this.
- One `EntityManagerFactory` per datasource group; entities carry domain
  behavior directly — see [ADR-0002](../adr/0002-single-emf-per-datasource.md).

## Tables

| Prefix | Owner | Examples |
|--------|-------|----------|
| `sys_` | Platform / admin-user / meta | `sys_user`, `sys_role`, `sys_menu`, `sys_dept`, `sys_dict_type`, `sys_meta_table` |
| `cms_` | CMS bounded context (`archforge-module-cms`; was `blog_` before the rename) | `cms_article`, `cms_category` |

New tables keep the prefix of their bounded context. Do not create unprefixed platform tables.

## HTTP and types

- Paths: `/admin/{resource}`, `/web/{resource}` — see [api-path.md](api-path.md).
- Request/response types: `UserCreateRequest`, `UserDetailResponse`. No new bare `XxxDTO` / `*ItemDTO`
  (the 11 legacy `*DTO` classes are frozen — ArchUnit fails on new ones).
- MapStruct: `XxxConvertor` (not `XxxMapper`) — ArchUnit enforces.
- Gradle modules: `archforge-` prefix — see [directory.md](directory.md).

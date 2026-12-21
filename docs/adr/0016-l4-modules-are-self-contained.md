# 0016. L4 business modules are self-contained

Date: 2026-12-21
Status: accepted

## Context

Four sources showed four shapes for a business module. `archforge-module-cms` keeps its controllers in
`server-admin`, publishes service interfaces and may not use `infrastructure` (ARCH-002).
`archforge-module-task` owns its controller (`internal.web`), uses `infrastructure` for auth and request context, and
called its repository `internal.repository.TaskDao`. The code generator wrote a third layout
(`generated.<x>.{domain,dao,dto,service,rest,error}`) and `archforge module new` a fourth (two empty packages).
An agent copies the nearest example, so every new module came out differently. `docs/specs/module-governance.md`
also places user-provided L4 modules in the user's own repository, where a controller cannot live in `server-admin`.
Three ArchUnit rules listed module packages by name, so a new module was not covered by any of them.

## Decision

An L4 business module (`archforge-module-<name>`, base package `<group>.<name>`) is self-contained:

- root package: `package-info.java` only — `@NullMarked` and
  `@ApplicationModule(id = "<name>", type = CLOSED, allowedDependencies = {"common", "infrastructure"})`;
- `api.domain` entities with behaviour, `api.dto` `*Request` / `*Response`, `api.errors` error codes and exception;
- `api.service` exists only when another module or a server consumes the service;
- `internal.dao` Spring Data interfaces named `*Repository`, `internal.service`, `internal.web` admin controllers
  under `/admin/<resource>`, every handler with its own `@SaCheckPermission`;
- Flyway migrations in `src/main/resources/db/migration/<name>/`.

`archforge-module-task` is the reference implementation. `archforge-module-cms` is the one documented exception:
both servers expose it with different contracts, so its controllers stay in the servers and ARCH-002 keeps it free of
`infrastructure`.

ARCH-005, ARCH-008 and ARCH-015 are written against the set of `@ApplicationModule(type = CLOSED)` packages that
are not application shells, instead of a list of package names. ARCH-015 also requires the `*Repository` name and
the `internal.dao` package. `ModuleWiringConsistencyTest` fails when an `archforge-module-*` Gradle module is not
assembled into `server-admin`.

## Consequences

- The code generator and `archforge module new` emit exactly this shape.
- A C-end API for an L4 module is a controller in `server-web` calling the module's `api.service` — that is when
  the module publishes a service interface.
- A new module is covered by the architecture rules the moment its root `package-info.java` exists.

## Alternatives considered

- Controllers in `server-admin` for every module (the cms shape): impossible for a module in a user's repository,
  and the generator would have to write into two Gradle modules.
- Keep both shapes as equals: the choice is made by whichever example the agent happens to read.

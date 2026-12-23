# 0019. Example modules: task is the copyable reference, cms is the capability tour

Date: 2026-12-23
Status: accepted

## Context

ADR-0016 names `archforge-module-task` the reference implementation, and the `add-business-module` skill tells agents
to copy it. It used 4 of the platform's 23 advertised capabilities, and carried bugs that every copy inherited (a
deleted task could still be started; `%` in a title search matched every row). Meanwhile 9 of the 11 platform
annotations had no caller in either example — `@Idempotent` built a key that never matched twice, and nobody could
have noticed. A business module also had no sanctioned way to ask "who is user 7" or to apply the data scope, because
the helpers lived in the user module and in `server-admin`.

## Decision

- **task is the reference: small and complete.** It carries what every business module needs and nothing else:
  declarative list query (`QueryHelp` + a `*Query` criteria object), data scope on reads and on commands, operation
  log, optimistic lock with a client-carried version, double-submit guard, owner lookup, one HTTP-level test.
  Its four methods without a caller (`deleteByUid`, `findByUid`, `getTask`, `getTasksByPage`) are deleted, and with
  them the one test that only exercised `getTasksByPage`.
- **cms is the tour.** Capabilities that only some modules need are shown there, inside one story — submit, review
  (approve / reject with a reason), scheduled publish, read: scheduled job, idempotency token, two-level cache, read
  replica.
- **Two kernel ports** let a `CLOSED` module stay inside `allowedDependencies = {"common", "infrastructure"}`:
  `common.auth.UserDirectory` (ids → display name and department; implemented by the user module) and
  `infrastructure.security.datascope.DeptTreeProvider` (implemented by `server-admin`).
  `DataScopeSpecification` moves to `infrastructure` and is generic.
- **A capability must have a caller.** `ExampleCapabilityCoverageTest` fails when a platform annotation is neither
  used by the example code nor listed with the reason it is not.
- **Admin CRUD endpoints have one shape** (`docs/specs/api-path.md`): `POST /admin/<r>` list, `POST /create`,
  `PUT /update`, `POST /delete`, `POST /{id}/<action>` or `POST /<action>` for state changes.

## Consequences

- Copying task now copies the data scope, the version check and the log. A module that must not have them removes
  them on purpose. Data scope governs which existing rows a caller may read or change (including create/reassign of
  an owner outside scope is deliberately allowed in task; a module where assignment implies ownership must validate
  the target owner itself).
- A new platform annotation needs an example (or a written reason) in the same change.
- `SysUserService` is no longer the way for a business module to read users; `UserDirectory` is.
- Demo rows exist only where `arch-forge.flyway.demo-data=true` (the `dev` profile); `db/demo` is outside
  `db/migration` so module discovery can never run it in staging or production.
- Both servers must share `arch-forge.cache.composite.key-prefix`, or an admin write never evicts the web
  server's local cache. Replica reads are for the public lists only: a read an author must see at once (their own
  articles, a detail with its version) stays on the primary.

## Alternatives considered

- **Put every capability into task.** Rejected: agents would copy cache, scheduler and replica routing into modules
  that need none of them.
- **Let task depend on the user module.** Rejected: ADR-0016 keeps L4 modules on `common` + `infrastructure`; a
  generated project's modules cannot see `admin-user` internals either.
- **Link the examples (a submitted article creates a review task).** Rejected: submission happens in `server-web`,
  tasks live in `server-admin`; that needs cross-process messaging the platform does not have.
- **Seed demo rows in ordinary migrations.** Rejected: every production database would get them.

---
name: add-business-module
description: Use when a requirement needs a new business table or a new CRUD-style business module in ArchForge — decides between the meta-table runtime (no code), the code generator (skeleton) and hand-written logic, and lists every wiring step after generation.
---

# Skill: add a business module

## 1. Does it need code at all?

| The requirement is… | Do |
|---|---|
| List / create / edit / delete / import / export on a table, with permissions and data scope | **No code.** Write `project-definition/meta/<table_code>.yaml` (contract: `spec/schemas/meta/table.schema.json`), plus the table's Flyway migration. The meta-table runtime and the admin's generic data page serve it. |
| The above **plus** behaviour: state transitions, validation across fields, calls to other modules, non-CRUD endpoints | **Generate the skeleton, then write the behaviour** (steps 2–5). |
| No table of its own (pure orchestration, an integration) | Hand-write a module in the same shape — copy `archforge-module-task` (ADR-0016, ADR-0019). |

## 2. Define

For prototypes and small internal tables served by the runtime, generate the physical schema offline:

```bash
./archforge meta ddl --table <table_code> --dir project-definition/meta
```

Review the complete CREATE TABLE and index SQL, then put it in the owning module's new Flyway migration.
The command prints SQL and does not apply it. Physical tables remain owned by Flyway (ADR-0007); file mode aborts
startup when a definition's physical table is missing. Runtime catalog/detail endpoints remain available with the
designer disabled. Grant `<table_code>:list|add|edit|remove|import|export` through menus and role assignments;
design management requires `meta-table:design`, and code generation requires `meta-table:generate`.

Registering an existing business table makes it read-only by default. Use `writeEnabled: true` only when generic
writes may intentionally bypass the owning module's business rules. Use `hidden: true` for fields whose values
must be excluded from runtime lists/exports and rejected in writes, filters, and sorting. For long-lived tables
with business rules, follow the generated-module path below.

Write or update `project-definition/meta/<table_code>.yaml`. `tableCode` is lowercase with underscores; it becomes
the module directory (`archforge-module-<table-code>`), the package (`com.lesofn.archforge.<tablecode>`), the HTTP
path (`/admin/<table-code>`) and the permission prefix (`<table_code>:list|add|edit|remove|export|import`).

## 3. Preview, then generate

```bash
./archforge meta generate --table <table_code> --dry-run          # the file plan and the follow-ups; writes nothing
./archforge meta generate --table <table_code> --apply --error-module-code <free number 1..49>
```

Pick the error-module number from the free rows in `docs/specs/error-codes.md`. Over MCP `codegen_plan` previews, and `codegen_generate` previews by default; only explicit `apply: true` writes. Admin pages are generated only with `--frontend-dir`; normally write the page by hand with the
`frontend-page-dev` skill — the types come from `pnpm gen:api`.

## 4. Wire it in — the generator prints this list; do every line

1. `settings.gradle.kts`: `include("archforge-module-<table-code>")`
2. `archforge-server-admin/build.gradle.kts`: `api(project(":archforge-module-<table-code>"))`
3. `archforge-server-admin/.../Application.java`: add the package to `scanBasePackages`
4. `repos.yaml`: list the module
5. `docs/specs/error-codes.md`: a row for `<Entity>ProjectModule`
6. `./gradlew spotlessApply`
7. `./gradlew generateOpenApi` (needs Docker) and commit `spec/openapi.yaml` in the same change

`ModuleWiringConsistencyTest`, `AgentAssetsConsistencyTest` and `scripts/check-error-codes.py` fail with the name of
any step you missed — run `./gradlew verify -PexcludeTags=slow` and read them.

## 5. Write the behaviour

- State and invariants: methods on the entity in `api/domain/` (see `Task.start()` / `complete()`); the state
  field has no setter.
- Data scope in `archforge-module-task` governs reads and commands on existing rows; assigning a task to a user
  outside the caller's scope is allowed. If assignment grants ownership in your module, validate the target owner
  against `DataScopeContextHolder.get()` on create and reassign.
- What `archforge-module-task` shows, and where — copy the pattern, not the names:
  list filter `internal/dao/TaskQuery` + `QueryHelp`; data scope `@DataPermission` + `DataScopeSpecification` in
  `TaskService` (reads and commands); operation log `@Log` and double-submit guard `@RepeatSubmit` in
  `TaskController`; stale-editor check via `version` in `TaskService.updateTask`; user names through
  `common.auth.UserDirectory`, never the user module's services.
- Capabilities only some modules need (scheduled job, idempotency token, cache, read replica) are shown by the cms
  example, not by task — do not copy them into a module that does not need them.
- Orchestration and queries: `internal/service/<Entity>Service.java`.
- A new endpoint: `internal/web/<Entity>Controller.java`, with its own `@SaCheckPermission` and a `sys_menu` row in
  a **new** migration under `db/migration/<table-code>/`.
- Tests next to the code; `ModuleArchitectureTest` in the module keeps the shape — never delete it.

The module's own `AGENTS.md` repeats this for whoever opens it later.

## 6. Changing the definition later

Edit the YAML, then `./archforge meta generate --table <table_code> --refresh --dry-run`. Files you never touched are
`UPDATE`; files you edited or deleted, and every existing file under `src/main/resources/db/migration/`, are
`SKIPPED_MODIFIED` and left untouched. **Existing migrations are never rewritten** (Flyway validates their checksums):
write a new `V<n>__<what>.sql` migration for the schema change. Port other desired changes into skipped files by hand.
Nothing is ever deleted.

## Do not

- Hand-edit `archforge-codegen-golden/` — it is the generator's output; change the template and regenerate
  (`-Pgolden.update=true`).
- Put a business module under `archforge-builtin/` (that is L3, capped and reviewed —
  `docs/specs/module-governance.md`).
- Generate into an existing hand-written module: the generator refuses a non-empty directory without `--refresh`,
  and with it skips every file it did not write.

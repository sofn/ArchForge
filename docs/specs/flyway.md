# Flyway history gaps

`archforge-common/archforge-common-jpa/src/main/resources/db/migration/__root/` currently has
**V1–V4, V6–V18, V20–V30, V33**. There is **no V5 and no V19** in the repository.

`db/migration/` is split per directory: `__root/` holds the shared legacy
sequence (written to the default `flyway_schema_history`, runs first), and every
other `db/migration/<module>/` directory is a module-owned sequence with its own
history table `flyway_schema_history_<module>` — see `FlywayConfig`'s module
orchestrator. Module jars ship `db/migration/<module>/V1__*.sql`; their version
numbers are module-local and restart at V1.

Migrations live on the shared classpath so `server-admin` and `server-web`
migrate the same `archforge` database (Flyway serialises concurrent runs via
the history-table lock).

## Why

- **V4.1 / V5** were the Quartz-era schema. They were deleted when scheduling
  moved to db-scheduler. `V23__replace_quartz_with_db_scheduler.sql` creates the
  new tables on a fresh database and, on a legacy database, drops `qrtz_*` /
  `sys_quartz_*` and deletes the stale V4.1/V5 rows from `flyway_schema_history`.
- **V19** was removed from the tree the same way (gap, not a pending file).

## Configuration: `arch-forge.flyway.*`

Spring Boot 4 ships no Flyway auto-configuration (and flyway-core carries none),
so `spring.flyway.*` keys bind to nothing in this project. Migration is wired by
`com.lesofn.archforge.common.persistence.FlywayConfig`, gated on
`arch-forge.flyway.enabled` and configured via `arch-forge.flyway.*`
(`FlywayProperties`). EMF ordering is enforced by
`FlywayDependencyBeanFactoryPostProcessor` (depends on the single `jpaConfig`).

`application-prod.yaml` / `application-staging.yaml` (both servers) set:

```yaml
arch-forge:
  flyway:
    enabled: true
    ignore-migration-patterns: "*:missing"
```

That lets an **existing** database whose `flyway_schema_history` still lists
deleted versions start up. It also **hides a future accidental delete** of a
migration file — Flyway will treat it as "missing" instead of failing.

Flyway's ignore patterns are `type:state` pairs — they cannot whitelist specific
versions. The exit criterion for dropping `*:missing` is therefore **every
environment has migrated past V23** (V23 deletes the stale history rows, after
which "missing" is never reported). Remove the key at that point; do not widen
the pattern before it.

Recent `__root` versions that change permissions (seed data, not schema):

- **V28** — buttons `system:scheduler-job:add` / `edit` / `remove` under the scheduler menu, granted to the admin
  role only (jobs invoke bean methods reflectively). The scheduler endpoints used to check `monitor:job:*`, which no
  menu ever granted; `PermissionSeedConsistencyIntegrationTest` now fails on any checked permission no menu grants.

- **V33** — meta-table hardening: managed-table `write_enabled`, server-enforced column `is_hidden`, and removal
  of the `search_type` default so unspecified modes fall back by field type. Existing explicit modes are retained.

When adding a new version, never reuse V5 or V19. **V31 and V32 are reserved by the parallel account-safety and
chat-stream changes**; the next unreserved `__root` version after this change is **V34**. Check all pending branches
before allocating a shared version.
Module-local migrations version independently (next `cms`/`task` file is V2).

### Required merge and upgrade order for V31–V33

Merge [#25](https://github.com/sofn/ArchForge/pull/25), then
[#26](https://github.com/sofn/ArchForge/pull/26), then
[#29](https://github.com/sofn/ArchForge/pull/29) into `main`. **#26 must precede #29**: reserving V31/V32 does
not make them safe to introduce after a database has executed V33. Flyway out-of-order execution stays disabled.

Do not deploy a standalone #29 artifact to a retained database before V31/V32 are available. A combined artifact
containing V31, V32 and V33 applies them in order; a separate intermediate deployment is unnecessary. Fresh,
disposable test databases may run the PR artifact, but must not be reused for a later upgrade that introduces
lower versions. Do not change applied migration files, history rows, ignore patterns or out-of-order settings to
work around the sequence.

## Known stale comment: `V23`

`V23__replace_quartz_with_db_scheduler.sql` still says the REST path "stays `/quartz`"; `V24` renamed it to
`/admin/scheduler-job`. **Do not fix the comment.** Flyway checksums the whole file, comments included — editing an
applied migration makes every existing database fail `validateOnMigrate` at startup. The current truth lives in
`standard.md` §3.8.

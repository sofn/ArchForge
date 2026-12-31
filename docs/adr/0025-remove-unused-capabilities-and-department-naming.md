# 0025. Remove unused capabilities and clarify department metadata

Date: 2026-12-31
Status: accepted

## Context

The owner-approved roadmap found no production caller of ApiSign or AESEncrypter. Keeping their registration and dedicated tests presents unsupported product capabilities. Metadata tenantColumn actually selects the department column for row scope; the name implies a tenant boundary the product does not implement.

## Decision

Remove the unused ApiSign package, automatic registration and dedicated tests, and remove AESEncrypter and its dedicated tests. This is an approved product capability removal, not a response to a failing gate. Retain the universal example-capability guard and all authentication, authorization, rate-limit and idempotency checks. The Admin TOTP implementation remains independent and uses standard AES-GCM storage with an externally configured key.

Use departmentColumn in Java, generated contracts, JSON and YAML output. Accept the legacy tenantColumn JSON/YAML input and reject differing values when both names are supplied, regardless of property order. Retain the physical tenant_column mapping; do not rewrite existing migration files or add unnecessary DDL.

Document read/write data-source routing as verified routing with primary fallback. The local validation does not establish a real PostgreSQL replica, replication lag or failover behavior. ChatAI remains an example capability with tested streaming, not a production conversational platform.

## Consequences

- Third-party code using ApiSign or AESEncrypter must supply its own explicit implementation; there is no replacement platform setting.
- Metadata callers receive departmentColumn and must regenerate client types; old input files continue to load.
- Dedicated removed-capability tests disappear with the product source; no thresholds, suppressions or gates are weakened.
- Existing database mappings and department row-scope semantics remain compatible.

## Alternatives considered

Keeping unused helpers preserves a capability nobody exercises. Adding a third-party signing endpoint or generic field encryption would expand the approved product scope. Renaming the database column would add migration risk without changing behavior. Silently choosing between conflicting aliases would make import results depend on field order.

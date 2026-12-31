# Changelog

## 0.1.0 — unreleased

The first platform distribution is being prepared. No 0.1.0 artifacts or release tag have been published.

Features already merged in the source repository:

- Java 25 and Spring Boot 4.2, separate admin and web applications, sa-token realms and OpenAPI contract checks.
- The task reference module with declarative query filters, data scope and optimistic version checks (a98f8957).
- CMS review reasons, scheduled publication and author editing of drafts (f80a7b7d), shared two-level cache (bf1ed63b) and optional replica routing (1dfb1bb0).
- React SPA behind a Node BFF (ADR-0018), and an all-in-one image whose nginx configuration is checked during the build (6a205f5b).

This change prepares the 12-artifact platform publication, standalone CLI, clean scaffold smoke and versioned multi-architecture images. See [releasing](docs/releasing.md) for the publication checklist and [breaking changes](docs/breaking-changes.md) before upgrading. Future roadmap work is recorded only after it merges.

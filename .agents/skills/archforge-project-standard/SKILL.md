---
name: archforge-project-standard
description: Use when writing or reviewing ArchForge backend Java code, adding a Gradle module, or auditing structure — the canonical standard for tech stack, module layout, code style, configuration, testing and deployment.
---

# ArchForge Project Standard

Read [`standard.md`](standard.md) — only the section the task needs:

| Task | Section |
|------|---------|
| New module, dependency direction | §2 Module Structure |
| Java style, Lombok, null-safety, JDK 25 idioms | §3 Code Standards |
| Paged search endpoint | §3.9 Query Pattern |
| Profiles, secrets, datasources | §4 Configuration Standards |
| Tests, tags, Testcontainers | §5 Testing Standards |
| Docker, Flyway, health, observability | §6 Deployment Standards |
| Adding a library | §7 Dependency Management |

The gates in `AGENTS.md` are the arbiter: where `standard.md` and a gate disagree, the gate is right and
`standard.md` has a bug — fix it in the same change.

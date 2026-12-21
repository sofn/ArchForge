---
name: cross-module-change
description: Use when one change touches the API contract together with its implementation, or spans more than one of ArchForge / ArchForgeAdmin / ArchForgeWeb — commit order, contract regeneration, client type regeneration.
---

# Skill: cross-module change

Use when a change touches the contract plus its implementation, or spans more than one of ArchForge /
ArchForgeAdmin / ArchForgeWeb.

The contract lives in this repository at `spec/openapi.yaml` and is **generated** from the two servers. A contract
change and the backend change that causes it belong in the **same** commit.

## Order

```
1. Backend implementation (controllers, request/response types, enums)
2. ./gradlew generateOpenApi  → spec/openapi.yaml      same commit as 1
   spec/enums.yaml (hand-maintained)                    same commit as 1
3. ArchForgeAdmin and/or ArchForgeWeb: pnpm gen:api    own commit, per repository
```

Never hand-edit `spec/openapi.yaml`. Never start in a client and "make the backend fit later".

## Checklist

- [ ] Read [`repos.yaml`](../../../repos.yaml) and [`docs/architecture.md`](../../../docs/architecture.md)
- [ ] Paths follow [`docs/specs/api-path.md`](../../../docs/specs/api-path.md)
- [ ] Response format follows [`docs/specs/api-response.md`](../../../docs/specs/api-response.md)
- [ ] Enums updated in [`spec/enums.yaml`](../../../spec/enums.yaml)
- [ ] `spec/openapi.yaml` regenerated in the **same commit** as the backend change
- [ ] CI: `oasdiff` breaking check against the target branch passes
- [ ] Frontend clients regenerate types (`pnpm gen:api`) and commit in their own repository, one commit each
      (no submodule, no `Co-Authored-By`)
- [ ] Do not modify a sibling repository unless the task requires it

## Ports (do not swap)

`8080` admin API · `8081` web API · `8848` admin UI · `3000` C-end UI

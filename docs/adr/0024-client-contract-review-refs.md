# ADR-0024: Client contract references during review

Status: accepted
Date: 2026-12-31

## Context

A backend API and its generated client types belong to separate pull requests. Client CI normally reads the backend's main contract, so a correct client change fails its contract check until the backend PR is merged. Removing that check would hide stale types.

## Decision

Client PR checks may use the exact backend commit recorded in `.github/backend-contract-ref`. The value must be a full hexadecimal commit ID from the same owner's ArchForge repository. CI still regenerates types and requires a clean diff against that generated contract. The recorded ref is a reviewed part of the client PR.

On pushes to main, CI always reads backend main. This retains the production synchronization check and makes merging the backend first mandatory. No contract is copied or hand-edited, and no check is skipped or converted into a warning.

## Consequences

Linked PRs can be validated before merging without deploying or publishing. A client PR that changes its required contract updates the reference. PR descriptions identify the backend dependency; the main check still catches an incorrect merge order.

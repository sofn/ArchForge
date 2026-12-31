# ADR-0020: Product delivery and secret gates

Status: accepted
Date: 2026-12-31

## Context

Backend compilation and jar startup did not cover the all-in-one nginx, BFF and s6 packaging. A duplicate nginx directive reached main and broke deployment. Secrets are managed in environment files and have no dedicated PR gate.

## Decision

Every product PR builds the all-in-one image with explicitly pinned client commits and starts the real production compose in an isolated project. The smoke requires both readiness probes, both browser applications, both proxied APIs and mounted service logs. No collector is part of that compose, so tracing sampling defaults to zero and operators can opt in.

A separate gitleaks CLI job blocks current source and incoming PR commits; a separately named manual Historical Secret Audit scans all history, retains its real failure and publishes redacted findings and checks the scanner against a temporary positive and negative fixture. The CLI version is pinned, release checksums are verified and findings are redacted. An initial full-history audit found 11 detector findings in throwaway test fixtures and deleted historical files. The owner explicitly approved separating historical review from the blocking current/incoming gate; historical findings remain visible and are not labelled clean. No ignored baseline or retry loop is added. PR jobs have read-only permissions and never publish artifacts.

## Consequences

Product PRs require Docker and frontend builds. Updating a client pin is an intentional, reviewable integration change. Failures retain application logs before cleaning the smoke's containers and volumes. Real secrets must be removed and rotated; a failing gate is not repaired by an exclusion.

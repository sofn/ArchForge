# ADR-0021: Release distribution contract

Status: accepted
Date: 2026-12-31

## Context

The scaffold consumes platform Maven coordinates, but they currently exist only in mavenLocal. Users must clone and build the platform before using it. Application packaging and CLI installation also lack versioned public artifacts.

## Decision

Publish the existing 11 Java-module release set and its BOM to Maven Central, with sources, Javadocs, complete POM metadata and signatures. Resolve generated applications from Central by default; a local file repository is an explicit smoke-test input. Package the CLI jar and checksum as GitHub Release assets, keeping `new` and `module new` independent of a clone.

Use a single Gradle version for artifacts, CLI and image labels. Build and start the five product images on native amd64 and arm64 runners before publication. Prepare releases without credentials; an explicit owner publication uses the protected release environment and fails when its credentials are missing.

Build input-selected client revisions inside their existing Dockerfile build stages and export only the compiled client assets into fresh directories owned by the backend build, never into input-controlled checkout paths. Reject symlinks, special files and unexpected output types before packaging. Do not run their package scripts directly on the workflow runner or pass runner credentials, cache tokens or its Docker socket into the build. Checkouts do not persist Git credentials. This isolates client build code from the default-branch Actions cache and publishing credentials while retaining native image builds and startup verification.

Resolve each client ref once with full history and require the exact commit to be an ancestor of that repository's fetched main. Preparation and publication reject unmerged client revisions; the description "reviewed" alone is insufficient. Native build jobs consume those validated immutable commits.

## Consequences

Central namespace verification and signing credentials are owner prerequisites. Source-only designer/meta/db tools remain source-only. A successful local publication validates the dependency closure, not anonymous public availability. No release, tag, registry push or production deployment is performed by preparing this PR.

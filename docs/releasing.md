# Releasing ArchForge

0.1.0 is the first planned distribution; this PR prepares the process and does not publish it. The version comes from `archforgeVersion` in `gradle.properties`. Tags use `v<version>`, and Maven, CLI and OCI metadata must match it. Use SemVer: pre-1.0 minor versions may break source compatibility; patch versions preserve documented behavior. Record breaking changes and upgrade instructions in `breaking-changes.md`, then generate the changelog from actual merged commits.

The release set is the BOM plus the three common modules, infrastructure, admin-user, meta-runtime and five starters. Designer, example domains and servers are application/source components rather than Maven platform publications. The CLI jar is a GitHub Release asset, not part of the Maven set.

Maven Central is the public consumption target. Before publishing, the owner must verify the `com.lesofn.archforge` namespace in Central Portal, make the signing public key available to Central's supported keyservers, and configure the Portal token and in-memory signing credentials in the protected `release` environment. Verify the public key fingerprint against the intended release identity. GitHub Packages is not an anonymous Maven download substitute. Missing credentials must fail an explicit publishing request.

A release preparation run builds the local Maven repository and checks its coordinate closure, boots a generated `archforge new` project with a generated module in a clean Gradle directory, packages the standalone CLI with SHA256 checksums, and builds and smokes all five images on native amd64 and arm64 runners. Public publication is a separate, explicit owner action after all preparation checks succeed.

The installer and CLI require JDK 25 or later. The standalone jar supports `new` and `module new` outside a clone. `meta`, code generation and database commands still need an ArchForge source checkout; do not advertise them as independent platform binaries.

Before the owner publishes:

1. Complete one coordinated merge batch: ArchForgeAdmin#6 then#7, ArchForgeWeb#24 then#25, and ArchForge#30. Confirm
   every repository's default-branch checks against the completed backend contract before deploying/adopting the new
   backend. This keeps forced-change sessions paired with their password-change UI. Include Demo#1/#2 gateway/seed
   changes before updating the public demo. Review `CHANGELOG.md` and upgrade instructions.
2. Run every Gradle gate and the real product/scaffold startup smokes.
3. Confirm Central namespace, token, PGP signing identity and protected release environment.
4. Check both architecture-specific image startups and the exact client commit labels.
5. Create the matching tag from the reviewed commit and invoke publication explicitly on that tag.
6. Finish Portal publication, verify anonymous Central resolution, CLI checksums and GHCR pulls, then publish the draft and mark the changelog released.

No dry-run, local file repository or cross-compilation is evidence of public availability or native ARM startup.

Run the **Release preparation** workflow manually with the reviewed Admin/Web
refs already merged into their main branches and `publish=false`. The workflow resolves each client ref once,
requires that exact commit to be an ancestor of fetched main, checks the
complete Maven set, standalone installer and clean scaffold, then builds and
starts the five products on native amd64 and arm64 runners. It uploads prepared
assets and startup reports without registry or Central credentials. PR CI also
checks the Maven bundle, installer and clean scaffold.

For the separate owner publication, create the reviewed `v<version>` tag, invoke
the workflow on that tag with `publish=true`, and approve the protected `release`
environment. The job rejects any other ref, signs and uploads to Central as
`USER_MANAGED`, publishes the verified architecture archives and their version /
source SHA manifests, and creates a draft GitHub Release. The owner must finish
Central Portal publication and verify anonymous resolution before publishing the
draft. `SIGNING_KEY`, `SIGNING_PASSWORD`, `CENTRAL_USERNAME` and
`CENTRAL_PASSWORD` belong only to that environment.

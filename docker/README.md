# Product images

Release preparation builds five images: `archforge-server-admin`,
`archforge-server-web`, `archforge-admin`, `archforge-web-ui`, and `archforge`
(all-in-one). The single version comes from `gradle.properties`. Each image
records the backend, Admin and Web source commits in OCI labels.

`scripts/release/build-images.sh amd64` builds and loads the five native images.
Use `arm64` on a native ARM runner. `scripts/release/smoke-images.sh <arch>` starts
all five against private PostgreSQL/Redis resources, checks readiness and both
pages, and deletes only those resources. The release workflow runs this on
`ubuntu-latest` and `ubuntu-24.04-arm` before a multi-architecture manifest may
be published. Cross-building alone does not demonstrate ARM startup.

For workspace builds, `./archforge build --platform linux/arm64` forwards the
platform to Spring Boot image builds and frontend Docker builds; use
`--allinone --platform linux/arm64` for the product image. The all-in-one
Dockerfile maps `TARGETARCH=amd64` to s6 `x86_64` and `arm64` to `aarch64`, and
rejects other architectures. A Java 25 runtime is required on both architectures.

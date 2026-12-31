# All-in-one image: nginx + server-admin + server-web + web (Node BFF) under s6-overlay.
#
# Artifacts are pre-staged into context/ by `archforge build --allinone`:
#   context/server-admin.jar   archforge-server-admin bootJar
#   context/server-web.jar     archforge-server-web bootJar
#   context/admin/             ArchForgeAdmin dist (static SPA)
#   context/web/               ArchForgeWeb dist + dist-server + package.json
#
# Ports: 80 (web, nginx → web BFF :3000) · 8088 (admin, nginx → SPA + /api → :8080)
# Processes: s6-overlay supervises nginx, server-admin, server-web, web.

FROM node:22-bookworm-slim AS node

FROM azul/zulu-openjdk:25
ARG S6_OVERLAY_VERSION=3.2.0.2
ARG TARGETARCH

RUN apt-get update \
    && apt-get install -y --no-install-recommends nginx curl xz-utils ca-certificates \
    && rm -rf /var/lib/apt/lists/* /etc/nginx/sites-enabled/default

# Node runtime for the web BFF server (glibc build — alpine musl won't run here).
COPY --from=node /usr/local/bin/node /usr/local/bin/node

# Fetch through BuildKit's artifact downloader (as the existing image did),
# rather than depending on network/proxy configuration inside a RUN container.
ADD https://github.com/just-containers/s6-overlay/releases/download/v${S6_OVERLAY_VERSION}/s6-overlay-noarch.tar.xz /tmp/
ADD https://github.com/just-containers/s6-overlay/releases/download/v${S6_OVERLAY_VERSION}/s6-overlay-x86_64.tar.xz /tmp/
ADD https://github.com/just-containers/s6-overlay/releases/download/v${S6_OVERLAY_VERSION}/s6-overlay-aarch64.tar.xz /tmp/
RUN case "$TARGETARCH" in amd64) s6_arch=x86_64 ;; arm64) s6_arch=aarch64 ;; \
        *) echo "Unsupported TARGETARCH: $TARGETARCH" >&2; exit 1 ;; esac \
    && tar -C / -Jxpf /tmp/s6-overlay-noarch.tar.xz \
    && tar -C / -Jxpf "/tmp/s6-overlay-${s6_arch}.tar.xz" \
    && rm /tmp/s6-overlay-*.tar.xz

COPY context/server-admin.jar /app/server-admin.jar
COPY context/server-web.jar /app/server-web.jar
COPY context/admin/ /srv/admin/
COPY context/web/ /srv/web/

COPY s6-rc.d/ /etc/s6-overlay/s6-rc.d/
COPY nginx.conf /etc/nginx/conf.d/allinone.conf
# a configuration nginx refuses must fail the build, not crash-loop in the running container
RUN nginx -t

EXPOSE 80 8088

HEALTHCHECK --interval=15s --timeout=5s --start-period=90s --retries=5 \
    CMD curl -fsS http://localhost:8080/livez >/dev/null \
    && curl -fsS http://localhost:8081/livez >/dev/null \
    && curl -fsS http://localhost:80/healthz >/dev/null \
    || exit 1

# the code takes "now" in the system zone; a container is UTC unless told otherwise
ENV TZ=Asia/Shanghai
ENTRYPOINT ["/init"]

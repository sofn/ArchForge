#!/usr/bin/env bash
set -euo pipefail
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
arch="${1:-amd64}"
[[ "$arch" = amd64 || "$arch" = arm64 ]] || { echo "Unsupported architecture: $arch" >&2; exit 1; }
version="$(sed -n 's/^archforgeVersion=//p' "$repo_root/gradle.properties")"
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "A release version is required" >&2; exit 1; }
admin_repo="${ARCHFORGE_ADMIN_REPO:-$repo_root/../ArchForgeAdmin}"
web_repo="${ARCHFORGE_WEB_REPO:-$repo_root/../ArchForgeWeb}"
admin_assets="${ARCHFORGE_ADMIN_ASSETS:-$admin_repo}"
web_assets="${ARCHFORGE_WEB_ASSETS:-$web_repo/apps/web}"
backend_sha="$(git -C "$repo_root" rev-parse HEAD)"
admin_sha="$(git -C "$admin_repo" rev-parse HEAD)"
web_sha="$(git -C "$web_repo" rev-parse HEAD)"
if [[ "${ARCHFORGE_RELEASE_SKIP_BUILD:-0}" != 1 ]]; then
  (cd "$repo_root" && ./gradlew :archforge-server-admin:bootJar :archforge-server-web:bootJar --max-workers=2 --no-daemon)
  (cd "$admin_repo" && pnpm install --frozen-lockfile && pnpm build)
  (cd "$web_repo" && pnpm install --frozen-lockfile && pnpm build)
fi
labels=(--label "org.opencontainers.image.version=$version" --label "org.opencontainers.image.revision=$backend_sha"
  --label "org.opencontainers.image.source=https://github.com/sofn/ArchForge"
  --label "com.lesofn.archforge.backend.revision=$backend_sha"
  --label "com.lesofn.archforge.admin.revision=$admin_sha" --label "com.lesofn.archforge.web.revision=$web_sha")
for service in admin web; do
  port=8080; [[ "$service" = web ]] && port=8081
  docker buildx build --load --platform "linux/$arch" "${labels[@]}" \
    --build-arg "JAR_FILE=archforge-server-$service/build/libs/archforge-server-$service.jar" \
    --build-arg "APP_PORT=$port" --build-arg "VERSION=$version" --build-arg "REVISION=$backend_sha" \
    -f "$repo_root/docker/fulljre/Dockerfile" -t "archforge-server-$service:$version-$arch" "$repo_root"
done
docker buildx build --load --platform "linux/$arch" "${labels[@]}" \
  --label "org.opencontainers.image.revision=$admin_sha" --label "org.opencontainers.image.source=https://github.com/sofn/ArchForgeAdmin" \
  -t "archforge-admin:$version-$arch" "$admin_repo"
docker buildx build --load --platform "linux/$arch" "${labels[@]}" \
  --label "org.opencontainers.image.revision=$web_sha" --label "org.opencontainers.image.source=https://github.com/sofn/ArchForgeWeb" \
  -t "archforge-web-ui:$version-$arch" "$web_repo"
context="$repo_root/docker/allinone/context"
rm -rf "$context"
mkdir -p "$context/web"
cp "$repo_root/archforge-server-admin/build/libs/archforge-server-admin.jar" "$context/server-admin.jar"
cp "$repo_root/archforge-server-web/build/libs/archforge-server-web.jar" "$context/server-web.jar"
cp -R "$admin_assets/dist" "$context/admin"
cp -R "$web_assets/dist" "$web_assets/dist-server" "$web_assets/package.json" "$context/web/"
docker buildx build --load --platform "linux/$arch" "${labels[@]}" -t "archforge:$version-$arch" "$repo_root/docker/allinone"
mkdir -p "$repo_root/build/release/images"
docker save -o "$repo_root/build/release/images/$arch.tar" \
  "archforge-server-admin:$version-$arch" "archforge-server-web:$version-$arch" \
  "archforge-admin:$version-$arch" "archforge-web-ui:$version-$arch" "archforge:$version-$arch"
echo "PASS: built five linux/$arch images with source labels; startup still requires smoke-images.sh"

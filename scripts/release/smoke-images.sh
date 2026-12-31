#!/usr/bin/env bash
set -euo pipefail
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
arch="${1:-amd64}"
native="$(docker info --format '{{.Architecture}}')"
case "$native" in x86_64) native=amd64 ;; aarch64) native=arm64 ;; esac
[[ "$arch" = "$native" ]] || { echo "Native $arch runner required; Docker host is $native" >&2; exit 1; }
version="$(sed -n 's/^archforgeVersion=//p' "$repo_root/gradle.properties")"
report="$repo_root/build/reports/release-images/$arch"
mkdir -p "$report"
probe_tmp="$(mktemp -d)"
project="archforge-release-$(basename "$probe_tmp" | tr '[:upper:]' '[:lower:]' | tr -cd 'a-z0-9')"
containers=()
cleanup() {
  result=$?; trap - EXIT
  for container in "${containers[@]}"; do
    docker logs "$container" > "$report/$container.log" 2>&1 || true
    docker rm -fv "$container" >/dev/null 2>&1 || true
  done
  docker volume rm "$project-db-data" "$project-redis-data" >/dev/null 2>&1 || true
  docker network rm "$project" >/dev/null 2>&1 || true
  rm -rf "$probe_tmp"
  exit "$result"
}
trap cleanup EXIT
docker network create "$project" >/dev/null
docker volume create --label "com.lesofn.archforge.smoke=$project" "$project-db-data" >/dev/null
docker volume create --label "com.lesofn.archforge.smoke=$project" "$project-redis-data" >/dev/null
password="$(openssl rand -hex 24)"
key="$(openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -outform DER 2>/dev/null | base64 -w0)"
containers+=("$project-db" "$project-redis")
docker run -d --name "$project-db" --network "$project" --network-alias postgres --memory 256m \
  -v "$project-db-data:/var/lib/postgresql/data" \
  -e POSTGRES_DB=archforge -e POSTGRES_USER=archforge -e "POSTGRES_PASSWORD=$password" postgres:17-alpine >/dev/null
docker run -d --name "$project-redis" --network "$project" --network-alias redis --memory 128m \
  -v "$project-redis-data:/data" redis:7-alpine >/dev/null
for attempt in $(seq 1 60); do
  if docker exec "$project-db" pg_isready -U archforge >/dev/null 2>&1; then break; fi
  sleep 1
done
env_args=(-e SPRING_PROFILES_ACTIVE=prod -e DB_MASTER_URL=jdbc:postgresql://postgres:5432/archforge
  -e DB_USERNAME=archforge -e "DB_PASSWORD=$password" -e REDIS_HOST=redis
  -e "ARCH_FORGE_RSA_PRIVATE_KEY=$key" -e CORS_ALLOWED_ORIGINS=http://localhost:8088
  -e WEB_PUBLIC_URL=http://localhost/api/proxy -e FILE_STORAGE_TYPE=local
  -e S3_ENDPOINT=http://localhost:9000 -e S3_ACCESS_KEY=unused -e S3_SECRET_KEY=unused -e S3_BUCKET=unused
  -e SAMPLING_PROBABILITY=0 -e JAVA_OPTS=-Xmx384m\ --enable-preview\ --enable-native-access=ALL-UNNAMED)
poll() {
  local url="$1" name="$2"
  for attempt in $(seq 1 120); do
    if curl -fsS "$url" > "$report/$name.response"; then return 0; fi
    [[ "$(docker inspect -f '{{.State.Running}}' "$name")" = true ]] || return 1
    sleep 2
  done
  echo "Readiness failed: $name" >&2; return 1
}
for service in admin web; do
  name="$project-$service"; containers+=("$name")
  port=8080; [[ "$service" = web ]] && port=8081
  docker run -d --name "$name" --network "$project" --network-alias backend --memory 768m \
    -p "127.0.0.1::$port" "${env_args[@]}" "archforge-server-$service:$version-$arch" >/dev/null
  url="http://$(docker port "$name" "$port")"
  poll "$url/readyz" "$name"
  grep -q '"status":"UP"' "$report/$name.response"
  if [[ "$service" = admin ]]; then
    ui="$project-admin-ui"; containers+=("$ui")
    docker run -d --name "$ui" --network "$project" --memory 128m -p 127.0.0.1::8080 "archforge-admin:$version-$arch" >/dev/null
    poll "http://$(docker port "$ui" 8080)/" "$ui"
    grep -qi '<html' "$report/$ui.response"
    docker stop "$ui" >/dev/null
  else
    ui="$project-web-ui"; containers+=("$ui")
    docker run -d --name "$ui" --network "$project" --memory 256m -p 127.0.0.1::3000 \
      -e "API_BASE_URL=http://$name:8081" -e SITE_URL=http://localhost "archforge-web-ui:$version-$arch" >/dev/null
    poll "http://$(docker port "$ui" 3000)/healthz" "$ui"
    curl -fsS "http://$(docker port "$ui" 3000)/zh" > "$report/web.html"
    grep -qi '<html' "$report/web.html"
    curl -fsS "http://$(docker port "$ui" 3000)/api/proxy/web/articles" > "$report/web-api.json"
    python3 - "$report/web-api.json" <<'PYTHON'
import json, sys
assert json.load(open(sys.argv[1]))['code'] == 0
PYTHON
    docker stop "$ui" >/dev/null
  fi
  docker stop "$name" >/dev/null
done
name="$project-allinone"; containers+=("$name")
docker run -d --name "$name" --network "$project" --memory 1536m -p 127.0.0.1::80 -p 127.0.0.1::8088 \
  "${env_args[@]}" -e JAVA_ADMIN_OPTS=-Xmx384m -e JAVA_WEB_OPTS=-Xmx256m "archforge:$version-$arch" >/dev/null
poll "http://$(docker port "$name" 80)/healthz" "$name"
for port in 8080 8081; do
  for attempt in $(seq 1 120); do
    if docker exec "$name" curl -fsS "http://localhost:$port/readyz" > "$report/readyz-$port.json"; then break; fi
    if (( attempt % 20 == 0 )); then echo "Waiting for all-in-one :$port readiness ($attempt/120 probes)"; fi
    sleep 2
  done
  grep -q '"status":"UP"' "$report/readyz-$port.json"
done
curl -fsS "http://$(docker port "$name" 80)/zh" > "$report/allinone-web.html"
curl -fsS "http://$(docker port "$name" 8088)/" > "$report/allinone-admin.html"
grep -qi '<html' "$report/allinone-web.html"
grep -qi '<html' "$report/allinone-admin.html"
curl -fsS "http://$(docker port "$name" 80)/api/proxy/web/articles" > "$report/allinone-web-api.json"
curl -fsS "http://$(docker port "$name" 8088)/api/admin/auth/getConfig" > "$report/allinone-admin-api.json"
python3 - "$report" <<'PYTHON'
import json, pathlib, sys
folder = pathlib.Path(sys.argv[1])
for filename in ('allinone-web-api.json', 'allinone-admin-api.json'):
    assert json.loads((folder / filename).read_text())['code'] == 0, filename
PYTHON
echo "PASS: five native linux/$arch product images started; readiness and pages checked"

#!/usr/bin/env bash
# Creates a private database/container network; never accepts a remote target.
set -euo pipefail
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
version="$(sed -n 's/^archforgeVersion=//p' "$repo_root/gradle.properties")"
arch="$(docker info --format '{{.Architecture}}')"
case "$arch" in x86_64) arch=amd64 ;; aarch64) arch=arm64 ;; esac
image="archforge-server-web:$version-$arch"
docker image inspect "$image" >/dev/null
report="$repo_root/build/reports/performance"
mkdir -p "$report"
probe_tmp="$(mktemp -d)"
project="archforge-perf-$(basename "$probe_tmp" | tr '[:upper:]' '[:lower:]' | tr -cd 'a-z0-9')"
cleanup() {
  result=$?; trap - EXIT
  docker logs "$project-app" > "$report/server.log" 2>&1 || true
  docker rm -fv "$project-app" "$project-db" "$project-redis" >/dev/null 2>&1 || true
  docker volume rm "$project-db-data" "$project-redis-data" >/dev/null 2>&1 || true
  docker network rm "$project" >/dev/null 2>&1 || true
  rm -rf "$probe_tmp"
  exit "$result"
}
trap cleanup EXIT
docker network create "$project" >/dev/null
docker volume create --label "com.lesofn.archforge.perf=$project" "$project-db-data" >/dev/null
docker volume create --label "com.lesofn.archforge.perf=$project" "$project-redis-data" >/dev/null
password="$(openssl rand -hex 24)"
key="$(openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -outform DER 2>/dev/null | base64 -w0)"
docker run -d --name "$project-db" --network "$project" --network-alias postgres --cpus 1 --memory 256m \
  -v "$project-db-data:/var/lib/postgresql/data" \
  -e POSTGRES_DB=archforge -e POSTGRES_USER=archforge -e "POSTGRES_PASSWORD=$password" postgres:17-alpine >/dev/null
docker run -d --name "$project-redis" --network "$project" --network-alias redis --cpus 0.5 --memory 128m \
  -v "$project-redis-data:/data" redis:7-alpine >/dev/null
for attempt in $(seq 1 60); do
  if docker exec "$project-db" pg_isready -U archforge >/dev/null 2>&1; then break; fi
  sleep 1
done
docker run -d --name "$project-app" --network "$project" --cpus 2 --memory 768m -p 127.0.0.1::8081 \
  -e SPRING_PROFILES_ACTIVE=prod -e DB_MASTER_URL=jdbc:postgresql://postgres:5432/archforge \
  -e DB_USERNAME=archforge -e "DB_PASSWORD=$password" -e REDIS_HOST=redis -e "ARCH_FORGE_RSA_PRIVATE_KEY=$key" \
  -e CORS_ALLOWED_ORIGINS=http://localhost:8088 -e WEB_PUBLIC_URL=http://localhost \
  -e FILE_STORAGE_TYPE=local -e S3_ENDPOINT=http://localhost:9000 -e S3_ACCESS_KEY=unused \
  -e S3_SECRET_KEY=unused -e S3_BUCKET=unused -e SAMPLING_PROBABILITY=0 \
  -e JAVA_OPTS=-Xmx384m\ --enable-preview\ --enable-native-access=ALL-UNNAMED "$image" >/dev/null
PERF_BASE_URL="http://$(docker port "$project-app" 8081)"
export PERF_BASE_URL
for attempt in $(seq 1 120); do
  if curl -fsS "$PERF_BASE_URL/readyz" > "$report/readiness.json"; then break; fi
  if (( attempt % 20 == 0 )); then echo "Waiting for baseline readiness ($attempt/120 probes)"; fi
  [[ "$(docker inspect -f '{{.State.Running}}' "$project-app")" = true ]] || exit 1
  sleep 2
done
grep -q '"status":"UP"' "$report/readiness.json"
docker exec -i "$project-db" psql -U archforge -d archforge -v ON_ERROR_STOP=1 <<'SQL'
TRUNCATE cms_article, cms_category RESTART IDENTITY;
INSERT INTO cms_category(id,name,slug,status,deleted) SELECT i,'Category ' || i,'category-' || i,1,0 FROM generate_series(1,10) i;
INSERT INTO cms_article(category_id,title,slug,summary,content,author_id,status,publish_time,deleted)
SELECT 1+(i%10),'Article ' || i,'article-' || i,'Fixed baseline article',repeat('x',1024),1,'PUBLISHED',timestamp '2026-01-01' + i * interval '1 second',0 FROM generate_series(1,1000) i;
ANALYZE cms_category;
ANALYZE cms_article;
SQL
{ uname -a; lscpu; free -m; node --version; docker version --format '{{.Server.Version}}'; git -C "$repo_root" rev-parse HEAD;
  git -C "$repo_root" status --short;
  docker image inspect "$image" --format '{{.Id}}'; docker inspect "$project-app" --format '{{json .HostConfig}}'; } > "$report/environment.txt"
PERF_OUTPUT="$report/baseline.json" node "$repo_root/scripts/perf/baseline.js"
echo "PASS: isolated fixed baseline recorded in $report"

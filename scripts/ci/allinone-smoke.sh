#!/usr/bin/env bash
# Build and boot the product stack. All resources belong to a unique compose project.
set -euo pipefail
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$repo_root"
report_dir="${ARCHFORGE_SMOKE_REPORT_DIR:-$repo_root/build/reports/allinone-smoke}"
mkdir -p "$report_dir"
smoke_tmp="$(mktemp -d)"
project="archforge-smoke-$(basename "$smoke_tmp" | tr '[:upper:]' '[:lower:]' | tr -cd 'a-z0-9')"
export DB_PASSWORD="$(openssl rand -hex 24)"
export ARCH_FORGE_RSA_PRIVATE_KEY="$(openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -outform DER 2>/dev/null | base64 -w0)"
export WEB_PORT=80 ADMIN_PORT=8088
compose=(docker compose -p "$project" -f "$smoke_tmp/compose.json")
cleanup() {
  result=$?
  trap - EXIT
  "${compose[@]}" logs --no-color > "$report_dir/containers.log" 2>&1 || true
  if [[ -d "$smoke_tmp/logs" ]]; then
    cp -R "$smoke_tmp/logs" "$report_dir/"
    # Java runs as root in the product image; hand only our temporary logs back
    # to the runner before removing the isolated resources.
    docker run --rm --network=none --user 0 --entrypoint chown \
      -v "$smoke_tmp/logs:/logs" archforge:allinone -R "$(id -u):$(id -g)" /logs
  fi
  "${compose[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
  rm -rf "$smoke_tmp"
  exit "$result"
}
trap cleanup EXIT
if [[ "${ARCHFORGE_SMOKE_SKIP_BUILD:-0}" != 1 ]]; then ./archforge build --allinone; fi
# Resolve paths with the real product compose, then replace host ports/volumes only.
docker compose -f docker/docker-compose.allinone.yml config --format json > "$smoke_tmp/base.json"
python3 - "$smoke_tmp" <<'PYTHON'
import json, pathlib, sys
folder = pathlib.Path(sys.argv[1])
config = json.loads((folder / "base.json").read_text())
# Compose config expands default project-scoped names; drop them so -p isolates
# volumes and networks too, rather than adopting a developer's existing database.
config.pop("name", None)
for section in ("volumes", "networks"):
    for resource in config.get(section, {}).values():
        resource.pop("name", None)
app = config["services"]["app"]
app["ports"] = [{"target": port, "published": "0", "host_ip": "127.0.0.1", "protocol": "tcp"} for port in (80, 8088)]
app["volumes"] = [{"type": "bind", "source": str(folder / "logs"), "target": "/app/logs"}]
app["environment"]["JAVA_ADMIN_OPTS"] = "-Xmx384m"
app["environment"]["JAVA_WEB_OPTS"] = "-Xmx256m"
(folder / "logs").mkdir()
(folder / "compose.json").write_text(json.dumps(config))
PYTHON
"${compose[@]}" up -d --wait --wait-timeout 240
web_url="http://$("${compose[@]}" port app 80)"
admin_url="http://$("${compose[@]}" port app 8088)"
"${compose[@]}" exec -T app curl -fsS http://localhost:8080/readyz >/dev/null
"${compose[@]}" exec -T app curl -fsS http://localhost:8081/readyz >/dev/null
curl -fsS "$web_url/zh" > "$report_dir/web.html"
curl -fsS "$admin_url/" > "$report_dir/admin.html"
grep -qi '<html' "$report_dir/web.html"
grep -qi '<html' "$report_dir/admin.html"
curl -fsS "$admin_url/api/admin/auth/getConfig" > "$report_dir/admin-config.json"
curl -fsS "$web_url/api/proxy/web/articles" > "$report_dir/articles.json"
python3 - "$report_dir" <<'PYTHON'
import json, pathlib, sys
folder = pathlib.Path(sys.argv[1])
for name in ("admin-config.json", "articles.json"):
    payload = json.loads((folder / name).read_text())
    if payload.get("code") != 0:
        raise SystemExit(f"{name}: backend request did not succeed")
PYTHON
for service in server-admin server-web; do
  test -s "$smoke_tmp/logs/$service/info.log"
  if grep -Eiq 'Failed to export|Failed to connect.*4318|Connection refused.*4318' "$smoke_tmp/logs/$service/"*.log; then
    echo "$service attempted to export traces without a collector" >&2
    exit 1
  fi
done
echo "PASS: prod all-in-one serves both applications and APIs; both readiness probes and mounted service logs verified"

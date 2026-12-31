#!/usr/bin/env bash
set -euo pipefail
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$repo_root"
repository_url="${1:-file://$repo_root/build/release-repository}"
report_dir="$repo_root/build/reports/scaffold-smoke"
mkdir -p "$report_dir"
probe_tmp="$(mktemp -d)"
app_pid=""
cleanup() {
  result="$1"
  trap - EXIT
  if [[ -n "$app_pid" ]]; then kill "$app_pid" 2>/dev/null || true; wait "$app_pid" 2>/dev/null || true; fi
  rm -rf "$probe_tmp"
  exit "$result"
}
trap 'cleanup $?' EXIT
cli_jar="$repo_root/archforge-cli/build/libs/archforge-cli.jar"
test -f "$cli_jar"
java --enable-preview -jar "$cli_jar" new scaffold-probe -d "$probe_tmp"
cd "$probe_tmp/scaffold-probe"
java --enable-preview -jar "$cli_jar" module new probe
if rg 'mavenLocal\(|project\(":archforge-' --glob '*.gradle.kts' .; then
  echo "Scaffold unexpectedly consumes source projects or mavenLocal" >&2; exit 1
fi
# Only the Gradle tool distribution may be reused. Dependency/build caches are fresh.
task_gradle_home="${GRADLE_USER_HOME:-$HOME/.gradle}"
export GRADLE_USER_HOME="$probe_tmp/gradle"
mkdir -p "$GRADLE_USER_HOME"
distribution="$(sed -nE 's|.*gradle-([0-9.]+)-bin.zip.*|gradle-\1-bin|p' gradle/wrapper/gradle-wrapper.properties)"
if [[ -n "$distribution" && -d "$task_gradle_home/wrapper/dists/$distribution" ]]; then
  mkdir -p "$GRADLE_USER_HOME/wrapper/dists"
  cp -R "$task_gradle_home/wrapper/dists/$distribution" "$GRADLE_USER_HOME/wrapper/dists/"
fi
./gradlew build :archforge-module-probe:build bootJar --no-daemon --max-workers=1 \
  -Dorg.gradle.jvmargs=-Xmx1g "-ParchforgeRepository=$repository_url" > "$report_dir/build.log" 2>&1
jar_file="$(find build/libs -name '*.jar' ! -name '*-plain.jar' -print -quit)"
test -n "$jar_file"
java -Xmx384m --enable-preview -jar "$jar_file" --server.port=0 > "$report_dir/server.log" 2>&1 &
app_pid=$!
for attempt in $(seq 1 90); do
  port="$(sed -nE 's/.*Tomcat started on port ([0-9]+).*/\1/p' "$report_dir/server.log" | tail -1)"
  if [[ -n "$port" ]] && curl -fsS "http://127.0.0.1:$port/readyz" > "$report_dir/readiness.json"; then
    grep -q '"status":"UP"' "$report_dir/readiness.json"
    echo "PASS: clean scaffold and generated module built; application ready after $attempt probes"
    cleanup 0
  fi
  if ! kill -0 "$app_pid" 2>/dev/null; then tail -80 "$report_dir/server.log"; exit 1; fi
  sleep 2
done
tail -80 "$report_dir/server.log"
echo "Scaffold never became ready" >&2
exit 1

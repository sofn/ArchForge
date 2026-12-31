#!/usr/bin/env bash
# Download, verify, then atomically install the standalone scaffolding CLI.
set -euo pipefail
version="${1:-}"
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "Usage: install.sh <release-version> [prefix]" >&2; exit 1; }
prefix="${2:-$HOME/.local}"
java_bin="${JAVA_HOME:+$JAVA_HOME/bin/}java"
java_version="$("$java_bin" -version 2>&1 | sed -nE 's/.*version "([0-9]+).*/\1/p' | head -1)"
if [[ ! "$java_version" =~ ^[0-9]+$ ]] || (( java_version < 25 )); then
  echo "ArchForge CLI requires JDK 25+" >&2; exit 1
fi
base_url="${ARCHFORGE_DOWNLOAD_BASE_URL:-https://github.com/sofn/ArchForge/releases/download/v$version}"
asset="archforge-cli-$version.jar"
download_tmp="$(mktemp -d)"
trap 'rm -rf "$download_tmp"' EXIT
curl --fail --silent --show-error --location "$base_url/$asset" -o "$download_tmp/$asset"
curl --fail --silent --show-error --location "$base_url/$asset.sha256" -o "$download_tmp/$asset.sha256"
expected="$(awk -v asset="$asset" '$2 == asset && $1 ~ /^[a-fA-F0-9]+$/ && length($1) == 64 {print tolower($1)}' "$download_tmp/$asset.sha256")"
actual="$(sha256sum "$download_tmp/$asset" | cut -d ' ' -f 1)"
[[ -n "$expected" && "$expected" = "$actual" ]] || { echo "CLI checksum verification failed" >&2; exit 1; }
"$java_bin" --enable-preview -jar "$download_tmp/$asset" --version
mkdir -p "$prefix/lib/archforge" "$prefix/bin"
# Stage on the destination filesystem so each rename is atomic.
jar_tmp=""
launcher_tmp=""
trap 'rm -rf "$download_tmp"; rm -f "$jar_tmp" "$launcher_tmp"' EXIT
jar_tmp="$(mktemp "$prefix/lib/archforge/.cli.XXXXXX")"
launcher_tmp="$(mktemp "$prefix/bin/.archforge.XXXXXX")"
cp "$download_tmp/$asset" "$jar_tmp"
cat > "$launcher_tmp" <<'LAUNCHER'
#!/usr/bin/env bash
set -euo pipefail
prefix="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
java_bin="${JAVA_HOME:+$JAVA_HOME/bin/}java"
java_version="$("$java_bin" -version 2>&1 | sed -nE 's/.*version "([0-9]+).*/\1/p' | head -1)"
if [[ ! "$java_version" =~ ^[0-9]+$ ]] || (( java_version < 25 )); then
  echo "ArchForge CLI requires JDK 25+" >&2; exit 1
fi
LAUNCHER
cat >> "$launcher_tmp" <<LAUNCHER
exec "\$java_bin" --enable-preview -jar "\$prefix/lib/archforge/$asset" "\$@"
LAUNCHER
chmod 0644 "$jar_tmp"
chmod 0755 "$launcher_tmp"
mv -f "$jar_tmp" "$prefix/lib/archforge/$asset"
mv -f "$launcher_tmp" "$prefix/bin/archforge"
echo "Installed $prefix/bin/archforge; add $prefix/bin to PATH"

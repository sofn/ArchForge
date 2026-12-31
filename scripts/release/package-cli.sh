#!/usr/bin/env bash
set -euo pipefail
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
version="$(sed -n 's/^archforgeVersion=//p' "$repo_root/gradle.properties")"
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "A release version is required" >&2; exit 1; }
output="${1:-$repo_root/build/release}"
mkdir -p "$output"
cp "$repo_root/archforge-cli/build/libs/archforge-cli.jar" "$output/archforge-cli-$version.jar"
cp "$repo_root/scripts/install.sh" "$output/install.sh"
(cd "$output" && sha256sum "archforge-cli-$version.jar" > "archforge-cli-$version.jar.sha256")
echo "Packaged CLI $version in $output"

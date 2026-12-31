#!/usr/bin/env bash
set -euo pipefail
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
probe_tmp="$(mktemp -d)"
trap 'rm -rf "$probe_tmp"' EXIT
version="$(sed -n 's/^archforgeVersion=//p' "$repo_root/gradle.properties")"
"$repo_root/scripts/release/package-cli.sh" "$probe_tmp/assets"
export ARCHFORGE_DOWNLOAD_BASE_URL="file://$probe_tmp/assets"
"$repo_root/scripts/install.sh" "$version" "$probe_tmp/prefix"
cd "$probe_tmp"
"$probe_tmp/prefix/bin/archforge" new standalone-probe
(cd standalone-probe && "$probe_tmp/prefix/bin/archforge" module new inventory)
test -f standalone-probe/archforge-module-inventory/build.gradle.kts
before="$(sha256sum "$probe_tmp/prefix/lib/archforge/archforge-cli-$version.jar")"
mkdir -p "$probe_tmp/shim"
cat > "$probe_tmp/shim/mktemp" <<'SHIM'
#!/usr/bin/env bash
if [[ "$*" = *'/bin/.archforge.'* ]]; then exit 1; fi
exec "$ARCHFORGE_SMOKE_REAL_MKTEMP" "$@"
SHIM
chmod +x "$probe_tmp/shim/mktemp"
if ARCHFORGE_SMOKE_REAL_MKTEMP="$(command -v mktemp)" PATH="$probe_tmp/shim:$PATH" \
  "$repo_root/scripts/install.sh" "$version" "$probe_tmp/prefix"; then
  echo "Launcher staging failure was ignored" >&2; exit 1
fi
if find "$probe_tmp/prefix" -name '.cli.*' -o -name '.archforge.*' | grep -q .; then
  echo "Failed installer left destination temporary files" >&2; exit 1
fi
[[ "$before" = "$(sha256sum "$probe_tmp/prefix/lib/archforge/archforge-cli-$version.jar")" ]]
printf corrupt >> "$probe_tmp/assets/archforge-cli-$version.jar"
if "$repo_root/scripts/install.sh" "$version" "$probe_tmp/prefix"; then
  echo "Corrupt download was installed" >&2; exit 1
fi
[[ "$before" = "$(sha256sum "$probe_tmp/prefix/lib/archforge/archforge-cli-$version.jar")" ]]
mkdir -p "$probe_tmp/old-jdk/bin"
printf '#!/usr/bin/env bash\necho '\''openjdk version "21.0.1"'\'' >&2\n' > "$probe_tmp/old-jdk/bin/java"
chmod +x "$probe_tmp/old-jdk/bin/java"
if JAVA_HOME="$probe_tmp/old-jdk" "$repo_root/scripts/install.sh" "$version" "$probe_tmp/prefix"; then
  echo "Unsupported JDK was accepted" >&2; exit 1
fi
echo "PASS: source-free new/module new; corrupt download and unsupported JDK rejected"

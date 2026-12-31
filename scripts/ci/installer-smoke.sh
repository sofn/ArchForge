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
real_java="${JAVA_HOME:+$JAVA_HOME/bin/}java"
if [[ "$real_java" = java ]]; then real_java="$(command -v java)"; fi
# Version shims verify eligibility at both entry points; jar execution delegates to the real available JDK.
for major in 25 26; do
  mkdir -p "$probe_tmp/version-jdk-$major/bin"
  cat > "$probe_tmp/version-jdk-$major/bin/java" <<'SHIM'
#!/usr/bin/env bash
if [[ "${1:-}" = -version ]]; then
  echo "openjdk version \"$ARCHFORGE_SMOKE_JAVA_MAJOR.0.1\"" >&2
  exit 0
fi
exec "$ARCHFORGE_SMOKE_REAL_JAVA" "$@"
SHIM
  chmod +x "$probe_tmp/version-jdk-$major/bin/java"
  ARCHFORGE_SMOKE_JAVA_MAJOR="$major" ARCHFORGE_SMOKE_REAL_JAVA="$real_java" JAVA_HOME="$probe_tmp/version-jdk-$major" \
    "$repo_root/scripts/install.sh" "$version" "$probe_tmp/prefix-jdk-$major"
  cli_version="$(ARCHFORGE_SMOKE_JAVA_MAJOR="$major" ARCHFORGE_SMOKE_REAL_JAVA="$real_java" \
    JAVA_HOME="$probe_tmp/version-jdk-$major" "$probe_tmp/prefix-jdk-$major/bin/archforge" --version)"
  [[ "$cli_version" = *"$version"* ]]
done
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
mkdir -p "$probe_tmp/version-reject/bin"
cat > "$probe_tmp/version-reject/bin/java" <<'SHIM'
#!/usr/bin/env bash
if [[ "${1:-}" = -version ]]; then
  echo "openjdk version \"$ARCHFORGE_SMOKE_REJECT_VERSION.0.1\"" >&2
  exit 0
fi
printf executed > "$ARCHFORGE_SMOKE_EXEC_MARKER"
exit 1
SHIM
cat > "$probe_tmp/version-reject/bin/curl" <<'SHIM'
#!/usr/bin/env bash
printf downloaded > "$ARCHFORGE_SMOKE_DOWNLOAD_MARKER"
exit 1
SHIM
chmod +x "$probe_tmp/version-reject/bin/java" "$probe_tmp/version-reject/bin/curl"
for unsupported in 21 24 invalid; do
  (
    export JAVA_HOME="$probe_tmp/version-reject" PATH="$probe_tmp/version-reject/bin:$PATH"
    export ARCHFORGE_SMOKE_REJECT_VERSION="$unsupported"
    export ARCHFORGE_SMOKE_EXEC_MARKER="$probe_tmp/unexpected-version-exec"
    export ARCHFORGE_SMOKE_DOWNLOAD_MARKER="$probe_tmp/unexpected-version-download"
    if "$repo_root/scripts/install.sh" "$version" "$probe_tmp/prefix"; then
      echo "Unsupported installer JDK was accepted: $unsupported" >&2; exit 1
    fi
    if "$probe_tmp/prefix/bin/archforge" --version; then
      echo "Unsupported launcher JDK was accepted: $unsupported" >&2; exit 1
    fi
    test ! -e "$ARCHFORGE_SMOKE_DOWNLOAD_MARKER"
    test ! -e "$ARCHFORGE_SMOKE_EXEC_MARKER"
  )
done
echo "PASS: source-free new/module new; checksum/staging guards; 25+ eligibility and old/malformed version rejection"

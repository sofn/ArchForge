#!/usr/bin/env bash
set -euo pipefail
secret_tmp="$(mktemp -d)"
trap 'rm -rf "$secret_tmp"' EXIT
mkdir "$secret_tmp/positive" "$secret_tmp/negative"
printf 'github_token = "ghp_%s"\n' "$(openssl rand -hex 18)" > "$secret_tmp/positive/config.txt"
printf 'No credentials are present.\n' > "$secret_tmp/negative/README.md"
set +e
gitleaks dir "$secret_tmp/positive" --no-banner --redact=100 > "$secret_tmp/positive.log" 2>&1
result=$?
set -e
if [[ "$result" != 1 ]]; then
  cat "$secret_tmp/positive.log"
  echo "scanner must reject the positive fixture with exit 1 (got $result)" >&2
  exit 1
fi
gitleaks dir "$secret_tmp/negative" --no-banner --redact=100
git init -q "$secret_tmp/git"
git -C "$secret_tmp/git" config user.name 'Secret gate fixture'
git -C "$secret_tmp/git" config user.email 'fixture@example.invalid'
cp "$secret_tmp/negative/README.md" "$secret_tmp/git/README.md"
git -C "$secret_tmp/git" add README.md
git -C "$secret_tmp/git" commit -qm 'Clean baseline'
baseline="$(git -C "$secret_tmp/git" rev-parse HEAD)"
cp "$secret_tmp/positive/config.txt" "$secret_tmp/git/config.txt"
git -C "$secret_tmp/git" add config.txt
git -C "$secret_tmp/git" commit -qm 'Generated credential fixture'
set +e
gitleaks git "$secret_tmp/git" --log-opts="$baseline..HEAD" --no-banner --redact=100 \
  > "$secret_tmp/incoming.log" 2>&1
result=$?
set -e
if [[ "$result" != 1 ]]; then
  cat "$secret_tmp/incoming.log"
  echo "incoming-commit scanner must reject the generated credential (got $result)" >&2
  exit 1
fi
baseline="$(git -C "$secret_tmp/git" rev-parse HEAD)"
git -C "$secret_tmp/git" rm -q config.txt
git -C "$secret_tmp/git" commit -qm 'Remove generated credential'
gitleaks git "$secret_tmp/git" --log-opts="$baseline..HEAD" --no-banner --redact=100
printf 'PASS: current and incoming scanners reject generated secrets; clean source and removal commits pass\n'

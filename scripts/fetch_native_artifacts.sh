#!/usr/bin/env bash
set -euo pipefail

# Download prebuilt vetra-native-artifacts (jniLibs/*.so + UniFFI Kotlin bindings)
# from the latest successful GitHub Actions run into core/vault-native/src/main/.
# Requires either `gh` CLI (authenticated) or GITHUB_TOKEN / GH_TOKEN with actions:read.

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST_DIR="$REPO_ROOT/core/vault-native/src/main"
REPO="${VETRA_GITHUB_REPO:-Tedbin/Vetra}"
ARTIFACT_NAME="vetra-native-artifacts"

if command -v gh >/dev/null 2>&1; then
  RUN_ID="$(gh run list --repo "$REPO" --workflow "ci.yml" --status success --limit 1 --json databaseId --jq '.[0].databaseId')"
  if [ -z "$RUN_ID" ] || [ "$RUN_ID" = "null" ]; then
    echo "Error: no successful Vetra CI run found for $REPO." >&2
    exit 1
  fi
  echo "==> Downloading $ARTIFACT_NAME from run $RUN_ID via gh..."
  gh run download "$RUN_ID" --repo "$REPO" --name "$ARTIFACT_NAME" --dir "$DEST_DIR"
  echo "==> Extracted into $DEST_DIR"
  exit 0
fi

TOKEN="${GITHUB_TOKEN:-${GH_TOKEN:-}}"
if [ -z "$TOKEN" ]; then
  echo "Error: neither 'gh' CLI nor GITHUB_TOKEN/GH_TOKEN is available." >&2
  echo "Install GitHub CLI (https://cli.github.com/) or export GITHUB_TOKEN with actions:read scope." >&2
  exit 1
fi

ARTIFACT_ID="$(
  curl -fsSL \
    -H "Authorization: Bearer ${TOKEN}" \
    -H "Accept: application/vnd.github+json" \
    "https://api.github.com/repos/${REPO}/actions/artifacts?name=${ARTIFACT_NAME}&per_page=10" \
  | python3 -c '
import json, sys
data = json.load(sys.stdin)
arts = [a for a in data.get("artifacts", []) if not a.get("expired")]
if not arts:
    sys.exit(1)
print(arts[0]["id"])
'
)"

TMP_ZIP="$(mktemp /tmp/vetra-native-artifacts.XXXXXX.zip)"
trap 'rm -f "$TMP_ZIP"' EXIT

echo "==> Downloading $ARTIFACT_NAME (artifact id=$ARTIFACT_ID) from $REPO..."
curl -fsSL \
  -H "Authorization: Bearer ${TOKEN}" \
  -H "Accept: application/vnd.github+json" \
  "https://api.github.com/repos/${REPO}/actions/artifacts/${ARTIFACT_ID}/zip" \
  -o "$TMP_ZIP"

mkdir -p "$DEST_DIR"
unzip -o "$TMP_ZIP" -d "$DEST_DIR" >/dev/null
echo "==> Extracted into $DEST_DIR"

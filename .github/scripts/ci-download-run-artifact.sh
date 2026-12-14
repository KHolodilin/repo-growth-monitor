#!/usr/bin/env bash
# Download a same-run artifact by logical prefix, preferring the current attempt then older
# producer attempts (needed when "Re-run failed jobs" skips successful producers).
# Usage: ci-download-run-artifact.sh <logical-prefix> <dest-dir>
# Example: ci-download-run-artifact.sh odc-data "$RUNNER_TEMP/dependency-check-data"
set -euo pipefail

PREFIX="${1:?logical artifact prefix}"
DEST="${2:?destination directory}"
RUN_ID="${GITHUB_RUN_ID:?}"
ATTEMPT="${GITHUB_RUN_ATTEMPT:?}"
REPO="${GITHUB_REPOSITORY:?}"

if [[ -z "${GH_TOKEN:-${GITHUB_TOKEN:-}}" ]]; then
  echo "GH_TOKEN/GITHUB_TOKEN required to list/download artifacts" >&2
  exit 1
fi
export GH_TOKEN="${GH_TOKEN:-$GITHUB_TOKEN}"

mkdir -p "${DEST}"
TMP="$(mktemp -d)"
trap 'rm -rf "${TMP}"' EXIT

# Resolve artifact ids for this run once.
ARTIFACTS_JSON="$(gh api "/repos/${REPO}/actions/runs/${RUN_ID}/artifacts?per_page=100")"

for a in $(seq "${ATTEMPT}" -1 1); do
  NAME="${PREFIX}-${RUN_ID}-${a}"
  ART_ID="$(
    python3 - <<'PY' "${ARTIFACTS_JSON}" "${NAME}"
import json, sys
payload = json.loads(sys.argv[1])
want = sys.argv[2]
for art in payload.get("artifacts") or []:
    if art.get("name") == want and not art.get("expired"):
        print(art["id"])
        break
PY
  )"
  if [[ -z "${ART_ID}" ]]; then
    continue
  fi
  echo "Downloading artifact ${NAME} (id=${ART_ID}) produced on attempt ${a}"
  gh api \
    -H "Accept: application/vnd.github+json" \
    "/repos/${REPO}/actions/artifacts/${ART_ID}/zip" > "${TMP}/artifact.zip"
  python3 - <<'PY' "${TMP}/artifact.zip" "${DEST}"
import sys, zipfile, pathlib
zf = zipfile.ZipFile(sys.argv[1])
dest = pathlib.Path(sys.argv[2])
dest.mkdir(parents=True, exist_ok=True)
zf.extractall(dest)
print("extracted to", dest)
PY
  exit 0
done

echo "No usable artifact found for ${PREFIX}-${RUN_ID}-[1..${ATTEMPT}]" >&2
exit 1

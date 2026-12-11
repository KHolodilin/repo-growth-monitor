#!/usr/bin/env bash
# Put the 429-retry mvn shim first on PATH for subsequent steps in this job.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "${HOME}/bin"
cp "${here}/ci-mvn-retry.sh" "${HOME}/bin/mvn"
chmod +x "${HOME}/bin/mvn"

if [[ -z "${GITHUB_PATH:-}" ]]; then
  echo "GITHUB_PATH is not set" >&2
  exit 1
fi
echo "${HOME}/bin" >> "${GITHUB_PATH}"

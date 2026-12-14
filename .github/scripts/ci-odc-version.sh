#!/usr/bin/env bash
# Resolve dependency-check.version from the root POM (no hardcoded second source).
set -euo pipefail
ROOT="${1:-.}"
# help:evaluate without -q can leak [INFO] banners into stdout even with -DforceStdout.
VERSION="$(
  mvn -B -ntp -q -N -f "${ROOT}/pom.xml" help:evaluate \
    -Dexpression=dependency-check.version -DforceStdout 2>/dev/null \
    | tr -d '\r' \
    | grep -v '^\[' \
    | grep -v '^$' \
    | tail -n 1
)"
if [[ -z "${VERSION}" || "${VERSION}" == *'null'* || "${VERSION}" == *'ERROR'* || "${VERSION}" == *'['* ]]; then
  # Fallback: parse the property from pom.xml without inventing a different version.
  VERSION="$(
    python3 - <<'PY' "${ROOT}/pom.xml"
import re, sys
text = open(sys.argv[1], encoding="utf-8").read()
m = re.search(r"<dependency-check\.version>([^<]+)</dependency-check\.version>", text)
if not m:
    raise SystemExit("dependency-check.version not found in pom.xml")
print(m.group(1).strip())
PY
  )"
fi
if [[ -z "${VERSION}" || "${VERSION}" == *'['* ]]; then
  echo "failed to resolve dependency-check.version (got: '${VERSION}')" >&2
  exit 1
fi
echo "${VERSION}"

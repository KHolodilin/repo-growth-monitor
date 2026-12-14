#!/usr/bin/env bash
# Pack verified collector-contracts JAR/POM + parent POM with manifest checksums.
# Resolves JAR via project.build.finalName + project.build.directory (never hardcodes version).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
OUT="${1:?output directory}"
ANALYZED_SHA="${2:?analyzed sha}"
RUN_ID="${3:?run id}"
RUN_ATTEMPT="${4:?run attempt}"
MODULE_POM="${ROOT}/collector-contracts/pom.xml"

mkdir -p "${OUT}"
cp "${ROOT}/pom.xml" "${OUT}/parent-pom.xml"
cp "${MODULE_POM}" "${OUT}/collector-contracts.pom"

# help:evaluate without -q leaks [INFO] banners into stdout even with -DforceStdout.
mvn_eval() {
  local expression="$1"
  local value
  value="$(
    mvn -B -ntp -q -f "${MODULE_POM}" help:evaluate \
      -Dexpression="${expression}" -DforceStdout 2>/dev/null \
      | tr -d '\r' \
      | grep -v '^\[' \
      | grep -v '^$' \
      | tail -n 1
  )"
  if [[ -z "${value}" || "${value}" == *'null object'* || "${value}" == *'ERROR'* ]]; then
    echo "failed to evaluate ${expression} (got: '${value}')" >&2
    exit 1
  fi
  printf '%s' "${value}"
}

FINAL_NAME="$(mvn_eval project.build.finalName)"
BUILD_DIR="$(mvn_eval project.build.directory)"
GROUP_ID="$(mvn_eval project.groupId)"
ARTIFACT_ID="$(mvn_eval project.artifactId)"
VERSION="$(mvn_eval project.version)"

JAR="${BUILD_DIR}/${FINAL_NAME}.jar"
if [[ ! -f "${JAR}" ]]; then
  echo "contracts JAR not found at ${JAR}" >&2
  echo "directory listing of ${BUILD_DIR}:" >&2
  ls -la "${BUILD_DIR}" >&2 || true
  exit 1
fi
# Reject classified jars if finalName somehow pointed wrong.
case "${JAR}" in
  *-sources.jar|*-javadoc.jar|*-tests.jar)
    echo "refusing classified jar: ${JAR}" >&2
    exit 1
    ;;
esac

cp "${JAR}" "${OUT}/collector-contracts.jar"
echo "packed ${JAR} as collector-contracts.jar (${GROUP_ID}:${ARTIFACT_ID}:${VERSION})"

sha256_file() {
  sha256sum "$1" | awk '{print $1}'
}

python3 - <<PY
import json, pathlib
out = pathlib.Path("${OUT}")
manifest = {
  "analyzedSha": "${ANALYZED_SHA}",
  "workflowRunId": "${RUN_ID}",
  "runAttempt": int("${RUN_ATTEMPT}"),
  "coordinates": {
    "groupId": "${GROUP_ID}",
    "artifactId": "${ARTIFACT_ID}",
    "version": "${VERSION}",
  },
  "build": {
    "finalName": "${FINAL_NAME}",
    "directory": "${BUILD_DIR}",
    "jarSource": "${JAR}",
  },
  "sha256": {
    "parent-pom.xml": "$(sha256_file "${OUT}/parent-pom.xml")",
    "collector-contracts.pom": "$(sha256_file "${OUT}/collector-contracts.pom")",
    "collector-contracts.jar": "$(sha256_file "${OUT}/collector-contracts.jar")",
  },
}
(out / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
print("wrote", out / "manifest.json")
PY

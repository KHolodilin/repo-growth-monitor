#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
OUT="${1:?output directory}"
ANALYZED_SHA="${2:?analyzed sha}"
RUN_ID="${3:?run id}"
RUN_ATTEMPT="${4:?run attempt}"

mkdir -p "${OUT}"
cp "${ROOT}/pom.xml" "${OUT}/parent-pom.xml"
cp "${ROOT}/collector-contracts/pom.xml" "${OUT}/collector-contracts.pom"

FINAL_NAME="$(
  mvn -B -ntp -f "${ROOT}/collector-contracts/pom.xml" help:evaluate \
    -Dexpression=project.build.finalName -DforceStdout 2>/dev/null | tr -d '\r' | tail -n 1
)"
BUILD_DIR="$(
  mvn -B -ntp -f "${ROOT}/collector-contracts/pom.xml" help:evaluate \
    -Dexpression=project.build.directory -DforceStdout 2>/dev/null | tr -d '\r' | tail -n 1
)"
JAR="${BUILD_DIR}/${FINAL_NAME}.jar"
if [[ ! -f "${JAR}" ]]; then
  echo "contracts JAR not found at ${JAR}" >&2
  exit 1
fi
cp "${JAR}" "${OUT}/collector-contracts.jar"

GROUP_ID="$(mvn -B -ntp -f "${ROOT}/collector-contracts/pom.xml" help:evaluate -Dexpression=project.groupId -DforceStdout 2>/dev/null | tr -d '\r' | tail -n 1)"
ARTIFACT_ID="$(mvn -B -ntp -f "${ROOT}/collector-contracts/pom.xml" help:evaluate -Dexpression=project.artifactId -DforceStdout 2>/dev/null | tr -d '\r' | tail -n 1)"
VERSION="$(mvn -B -ntp -f "${ROOT}/collector-contracts/pom.xml" help:evaluate -Dexpression=project.version -DforceStdout 2>/dev/null | tr -d '\r' | tail -n 1)"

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
  "sha256": {
    "parent-pom.xml": "$(sha256_file "${OUT}/parent-pom.xml")",
    "collector-contracts.pom": "$(sha256_file "${OUT}/collector-contracts.pom")",
    "collector-contracts.jar": "$(sha256_file "${OUT}/collector-contracts.jar")",
  },
}
(out / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
print("wrote", out / "manifest.json")
PY

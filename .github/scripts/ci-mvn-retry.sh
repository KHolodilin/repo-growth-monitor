#!/usr/bin/env bash
# Retry the real mvn only when Maven Central returns HTTP 429.
# Installed as ~/bin/mvn so later steps in the job pick it up first.
set -euo pipefail

self="$(readlink -f "$0")"
real=""
IFS=':' read -ra path_dirs <<< "${PATH}"
for dir in "${path_dirs[@]}"; do
  [[ -n "${dir}" ]] || continue
  candidate="${dir}/mvn"
  if [[ -x "${candidate}" ]]; then
    resolved="$(readlink -f "${candidate}" 2>/dev/null || true)"
    if [[ -n "${resolved}" && "${resolved}" != "${self}" ]]; then
      real="${resolved}"
      break
    fi
  fi
done

if [[ -z "${real}" ]]; then
  echo "ci-mvn-retry: system mvn not found on PATH" >&2
  exit 127
fi

attempts="${MVN_429_ATTEMPTS:-5}"
delay="${MVN_429_DELAY_SECONDS:-15}"
log="$(mktemp)"
trap 'rm -f "${log}"' EXIT

for ((i = 1; i <= attempts; i++)); do
  set +e
  "${real}" "$@" 2>&1 | tee "${log}"
  code="${PIPESTATUS[0]}"
  set -e
  if [[ "${code}" -eq 0 ]]; then
    exit 0
  fi
  if ! grep -q 'status code: 429' "${log}"; then
    exit "${code}"
  fi
  if [[ "${i}" -eq "${attempts}" ]]; then
    echo "Maven Central still returning 429 after ${attempts} attempts" >&2
    exit "${code}"
  fi
  echo "Maven Central 429, retry ${i}/${attempts} in ${delay}s" >&2
  sleep "${delay}"
  delay=$((delay * 2))
  if [[ "${delay}" -gt 60 ]]; then
    delay=60
  fi
done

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

attempts="${MVN_429_ATTEMPTS:-10}"
delay="${MVN_429_DELAY_SECONDS:-30}"
log="$(mktemp)"
trap 'rm -f "${log}"' EXIT

# Resolver's own 429 handler (count 3, interval up to 5 minutes) kept each
# demo-seed install attempt on Central for ~10 minutes and retried that ten
# times. Fail the invocation immediately and let this shim back off instead.
resolver_retry_limits=(
  -Daether.connector.http.retryHandler.count=0
  -Daether.connector.http.retryHandler.interval=1000
  -Daether.connector.http.retryHandler.intervalMax=1000
)

is_maven_central_429() {
  grep -Eqi 'status code: 429|Too Many Requests \(429\)|HTTP/1\.1 429|Returned status code 429' "${log}"
}

# A recorded 429 is not always replayed as HTTP 429 on the next process.
clear_failed_transfers() {
  local repo="${HOME}/.m2/repository"
  [[ -d "${repo}" ]] || return 0
  find "${repo}" -name '*.lastUpdated' -delete
  find "${repo}" -name '*.resolver-status.properties' -delete
}

for ((i = 1; i <= attempts; i++)); do
  set +e
  "${real}" "${resolver_retry_limits[@]}" "$@" 2>&1 | tee "${log}"
  code="${PIPESTATUS[0]}"
  set -e
  if [[ "${code}" -eq 0 ]]; then
    exit 0
  fi
  if ! is_maven_central_429; then
    exit "${code}"
  fi
  if [[ "${i}" -eq "${attempts}" ]]; then
    echo "Maven Central still returning 429 after ${attempts} attempts" >&2
    exit "${code}"
  fi
  echo "Maven Central 429, retry ${i}/${attempts} in ${delay}s" >&2
  clear_failed_transfers
  sleep "${delay}"
  delay=$((delay * 2))
  if [[ "${delay}" -gt 180 ]]; then
    delay=180
  fi
done

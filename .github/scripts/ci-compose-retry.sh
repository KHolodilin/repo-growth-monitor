#!/usr/bin/env bash
# Retry docker compose when Docker Hub answers HTTP 429.
# Other failures exit immediately.
set -euo pipefail

attempts="${DOCKER_429_ATTEMPTS:-8}"
delay="${DOCKER_429_DELAY_SECONDS:-20}"
log="$(mktemp)"
trap 'rm -f "${log}"' EXIT

is_docker_hub_429() {
  grep -Eqi '429 Too Many Requests|toomanyrequests|auth\.docker\.io/token: 429|You have reached your pull rate limit' "${log}"
}

for ((i = 1; i <= attempts; i++)); do
  set +e
  docker compose "$@" 2>&1 | tee "${log}"
  code="${PIPESTATUS[0]}"
  set -e
  if [[ "${code}" -eq 0 ]]; then
    exit 0
  fi
  if ! is_docker_hub_429; then
    exit "${code}"
  fi
  if [[ "${i}" -eq "${attempts}" ]]; then
    echo "Docker Hub still returning 429 after ${attempts} attempts" >&2
    exit "${code}"
  fi
  echo "Docker Hub 429, retry ${i}/${attempts} in ${delay}s" >&2
  sleep "${delay}"
  delay=$((delay * 2))
  if [[ "${delay}" -gt 180 ]]; then
    delay=180
  fi
done

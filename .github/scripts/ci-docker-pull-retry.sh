#!/usr/bin/env bash
# Make a Docker Hub library image available for Testcontainers.
# Hub 429 and the anonymous 401 that follows are retried, then the public ECR
# mirror is pulled and tagged with the Hub name. Other pull errors stop immediately.
# A local image is left untouched, so Testcontainers' default pull policy does not
# call the registry again.
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "usage: ci-docker-pull-retry.sh IMAGE" >&2
  exit 2
fi

image="$1"
attempts="${DOCKER_429_ATTEMPTS:-3}"
delay="${DOCKER_429_DELAY_SECONDS:-15}"
last_was_rate_limit=0

if docker image inspect "${image}" >/dev/null 2>&1; then
  echo "Image ${image} already present"
  exit 0
fi

is_hub_rate_limit() {
  grep -Eqi '429 Too Many Requests|toomanyrequests|auth\.docker\.io/token: 429|You have reached your pull rate limit|authentication required - incorrect username or password|Status 401' "$1"
}

pull_with_retry() {
  # Caller disables set -e. A failing return must not abort the script before the mirror fallback.
  local ref="$1"
  local log wait i code
  last_was_rate_limit=0
  wait="${delay}"
  for ((i = 1; i <= attempts; i++)); do
    log="$(mktemp)"
    docker pull "${ref}" >"${log}" 2>&1
    code=$?
    cat "${log}"
    if [[ "${code}" -eq 0 ]]; then
      rm -f "${log}"
      return 0
    fi
    if is_hub_rate_limit "${log}"; then
      last_was_rate_limit=1
      rm -f "${log}"
      if [[ "${i}" -eq "${attempts}" ]]; then
        return "${code}"
      fi
      echo "Registry rate limit pulling ${ref}, retry ${i}/${attempts} in ${wait}s" >&2
      sleep "${wait}"
      wait=$((wait * 2))
      if [[ "${wait}" -gt 180 ]]; then
        wait=180
      fi
      continue
    fi
    rm -f "${log}"
    return "${code}"
  done
}

set +e
pull_with_retry "${image}"
hub_code=$?
set -e
if [[ "${hub_code}" -eq 0 ]]; then
  exit 0
fi
if [[ "${last_was_rate_limit}" -ne 1 ]]; then
  exit "${hub_code}"
fi

name="${image%%:*}"
tag="${image#*:}"
if [[ "${image}" != *:* || "${name}" == */* || -z "${tag}" || "${tag}" == "${image}" ]]; then
  echo "Docker Hub rate limit persists and ${image} has no public ECR library mirror" >&2
  exit "${hub_code}"
fi

mirror="public.ecr.aws/docker/library/${name}:${tag}"
echo "Docker Hub rate limit persists; pulling ${mirror}" >&2
set +e
pull_with_retry "${mirror}"
mirror_code=$?
set -e
if [[ "${mirror_code}" -ne 0 ]]; then
  echo "Could not pull ${image} from Docker Hub or ${mirror}" >&2
  exit "${mirror_code}"
fi
docker tag "${mirror}" "${image}"
docker image inspect "${image}" >/dev/null
echo "Tagged ${mirror} as ${image}"

#!/bin/sh
set -eu

# Load Docker/Compose file secrets into env when the plain var is empty.
load_secret() {
  var_name="$1"
  file_var="${var_name}_FILE"
  eval "current=\${${var_name}:-}"
  eval "file_path=\${${file_var}:-}"
  if [ -z "${current}" ] && [ -n "${file_path}" ] && [ -f "${file_path}" ]; then
    value=$(cat "${file_path}")
    export "${var_name}=${value}"
  fi
}

load_secret GITHUB_TOKEN
load_secret POSTGRES_PASSWORD
load_secret SPRING_DATASOURCE_PASSWORD
load_secret AUTH_OIDC_CLIENT_SECRET
load_secret MANAGEMENT_PASSWORD
load_secret LIQUIBASE_PASSWORD

# Prefer dedicated datasource password; fall back to POSTGRES_PASSWORD for simple packs.
if [ -z "${SPRING_DATASOURCE_PASSWORD:-}" ] && [ -n "${POSTGRES_PASSWORD:-}" ]; then
  export SPRING_DATASOURCE_PASSWORD="${POSTGRES_PASSWORD}"
fi
if [ -z "${LIQUIBASE_PASSWORD:-}" ] && [ -n "${POSTGRES_PASSWORD:-}" ]; then
  export LIQUIBASE_PASSWORD="${POSTGRES_PASSWORD}"
fi

# Compose depends_on+healthcheck only orders `compose up`. After Docker Desktop /
# engine restart, restart:unless-stopped brings containers up in parallel and
# Liquibase can hit "the database system is starting up". Wait for TCP, then
# prefer a SQL readiness probe (pg_isready) when available. Product image is
# eclipse-temurin Alpine (no postgresql-client by default); fallback is a short
# grace after TCP. Never echo datasource passwords. IT-11: verify manually /
# compose smoke that wait_for_postgres exits 0 only after Postgres accepts work.
wait_for_postgres() {
  url="${SPRING_DATASOURCE_URL:-}"
  case "$url" in
    jdbc:postgresql://*) ;;
    *) return 0 ;;
  esac
  rest="${url#jdbc:postgresql://}"
  hostport="${rest%%/*}"
  host="${hostport%%:*}"
  port="${hostport##*:}"
  if [ "$host" = "$port" ]; then
    port=5432
  fi
  i=0
  while [ "$i" -lt 60 ]; do
    if command -v nc >/dev/null 2>&1 && nc -z -w 1 "$host" "$port" >/dev/null 2>&1; then
      break
    fi
    # BusyBox ash may support /dev/tcp; ignore failures when it does not.
    if (echo >/dev/tcp/"$host"/"$port") >/dev/null 2>&1; then
      break
    fi
    i=$((i + 1))
    sleep 1
  done
  if [ "$i" -ge 60 ]; then
    echo "Postgres at ${host}:${port} did not become reachable within 60s" >&2
    return 1
  fi
  wait_for_sql "$host" "$port"
}

# After TCP: prefer pg_isready; else require SPRING_DATASOURCE_* and use a tiny wait
# that exits with clear reason (Temurin image has no psql/pg_isready by default).
wait_for_sql() {
  host="$1"
  port="$2"
  user="${SPRING_DATASOURCE_USERNAME:-${POSTGRES_USER:-postgres}}"
  # Never echo password
  if command -v pg_isready >/dev/null 2>&1; then
    i=0
    echo "Waiting for Postgres to accept SQL at ${host}:${port}" >&2
    while [ "$i" -lt 60 ]; do
      if pg_isready -h "$host" -p "$port" -U "$user" -q; then
        return 0
      fi
      i=$((i + 1))
      sleep 1
    done
    echo "Postgres at ${host}:${port} did not become SQL-ready within 60s" >&2
    return 1
  fi
  # Fallback: TCP already passed; brief grace for 'starting up'
  echo "Waiting for Postgres to accept SQL (TCP-only grace; pg_isready unavailable)" >&2
  sleep 2
  return 0
}

wait_for_postgres

exec java ${JAVA_OPTS:-} -jar /app/app.jar "$@"

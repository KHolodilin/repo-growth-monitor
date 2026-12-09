#!/usr/bin/env bash
# Apply fixtures/demo SQL into Postgres (compose oneshot). Host psql is not required —
# this script runs inside the postgres image. Entire load is one transaction.
set -euo pipefail

: "${PGHOST:=postgres}"
: "${PGPORT:=5432}"
: "${PGUSER:=postgres}"
: "${PGDATABASE:=repogrowth_mock}"
: "${DEMO_PRESET:=ui}"
: "${DEMO_SEED:=1}"
: "${DEMO_HISTORY_DAYS:=30}"
: "${DEMO_BASE_DATE:=$(date -u +%F)}"
: "${FIXTURES_DIR:=/fixtures}"

export PGPASSWORD="${PGPASSWORD:-postgres}"

PSQL=(psql -v ON_ERROR_STOP=1 -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$PGDATABASE")

sql_null() {
  if [[ -z "${1:-}" ]]; then
    echo NULL
  else
    echo "$1"
  fi
}

echo "demo-seed: preset=$DEMO_PRESET seed=$DEMO_SEED history=$DEMO_HISTORY_DAYS base=$DEMO_BASE_DATE"

FILES=(
  00-params.sql
  05-users.sql
  10-catalog.sql
  20-publication.sql
  30-traffic-stats.sql
  40-search-topics.sql
  50-events.sql
)

{
  echo "BEGIN;"
  echo "DROP TABLE IF EXISTS demo_seed_config;"
  echo "CREATE TABLE demo_seed_config (
  preset text NOT NULL,
  seed bigint NOT NULL,
  user_count int,
  owner_count int,
  repository_count int,
  history_days int NOT NULL,
  base_date date NOT NULL
);"
  echo "INSERT INTO demo_seed_config (
  preset, seed, user_count, owner_count, repository_count, history_days, base_date
) VALUES (
  '${DEMO_PRESET}',
  ${DEMO_SEED},
  $(sql_null "${DEMO_USER_COUNT:-}"),
  $(sql_null "${DEMO_OWNER_COUNT:-}"),
  $(sql_null "${DEMO_REPOSITORY_COUNT:-}"),
  ${DEMO_HISTORY_DAYS},
  DATE '${DEMO_BASE_DATE}'
);"
  for f in "${FILES[@]}"; do
    echo "-- >>> ${f}"
    cat "${FIXTURES_DIR}/${f}"
    echo
  done
  echo "COMMIT;"
} | "${PSQL[@]}"

echo "demo-seed: done owners=$(${PSQL[@]} -Atc 'SELECT count(*) FROM github_owner')" \
  "repos=$(${PSQL[@]} -Atc 'SELECT count(*) FROM repository')" \
  "mock_logins=$(${PSQL[@]} -Atc 'SELECT count(*) FROM demo_mock_login')"

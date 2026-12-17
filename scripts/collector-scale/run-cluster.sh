#!/usr/bin/env bash
# Two backends, three collectors, PostgreSQL and a journaled GitHub stand.
# Does not build or replace the product Compose images.
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$root"
runtime="${LT_RUNTIME:-/tmp/rgm-lt}"
mkdir -p "$runtime/logs" "$runtime/reports"

export JAVA_HOME="${JAVA_HOME:-/opt/java/jdk-25.0.5.1+2}"
export PATH="${JAVA_HOME}/bin:/tmp/apache-maven-3.9.9/bin:${PATH}"

pg_image="postgres:18.7"
if ! docker image inspect postgres:18.7 >/dev/null 2>&1; then
  pg_image="postgres:18.6"
fi
if ! docker image inspect "$pg_image" >/dev/null 2>&1; then
  echo "Local Postgres image is missing. Refusing to pull." >&2
  exit 1
fi

jdbc="jdbc:postgresql://127.0.0.1:5436/repogrowth_lt"
export LT_JOURNAL="${LT_JOURNAL:-http://127.0.0.1:8090}"
export LT_METRICS="http://127.0.0.1:19081/actuator/metrics/jvm.memory.used?tag=area:heap,http://127.0.0.1:19083/actuator/metrics/jvm.memory.used?tag=area:heap,http://127.0.0.1:19101/actuator/metrics/jvm.memory.used?tag=area:heap,http://127.0.0.1:19111/actuator/metrics/jvm.memory.used?tag=area:heap,http://127.0.0.1:19121/actuator/metrics/jvm.memory.used?tag=area:heap"

stop_pid() {
  local file="$1"
  if [[ -f "$file" ]]; then
    local pid
    pid="$(cat "$file")"
    if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null || true
      wait "$pid" 2>/dev/null || true
    fi
    rm -f "$file"
  fi
}

wait_http() {
  local url="$1"
  local tries="${2:-90}"
  local i
  for ((i = 1; i <= tries; i++)); do
    if curl -fsS "$url" >/dev/null 2>&1; then
      return 0
    fi
    sleep 2
  done
  echo "Timed out waiting for $url" >&2
  return 1
}

echo "Building backend and collector jars from the working tree"
mvn -B -ntp -pl backend,github-collector -am package -DskipTests \
  -Dspotless.check.skip=true -Dspotbugs.skip=true -Dpmd.skip=true \
  -Dcheckstyle.skip=true -Ddependency-check.skip=true -Dpit.skip=true \
  -Djacoco.skip=true >"$runtime/maven-package.log"

mvn -B -ntp -pl backend -DincludeScope=runtime -Dmdep.outputFile="$runtime/backend.cp" \
  dependency:build-classpath >>"$runtime/maven-package.log"
mvn -B -ntp -pl github-collector -DincludeScope=runtime -Dmdep.outputFile="$runtime/collector.cp" \
  dependency:build-classpath >>"$runtime/maven-package.log"

backend_cp="backend/target/classes:$(cat "$runtime/backend.cp")"
driver_cp="backend/target/test-classes:${backend_cp}"
collector_cp="github-collector/target/classes:$(cat "$runtime/collector.cp")"

cat >"$runtime/backend.json" <<'EOF'
{"rgm":{"credentials":{"enabled":true,"active-key-id":"mock","cache-lease":"2s","encryption-keys":{"mock":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="}},"github-budget":{"core-hourly":500000,"search-per-minute":100000,"core-reserve":1,"search-reserve":1,"permit-lease":"30s","allowed-public-identities":["github:anonymous:lt-nat"]},"orchestration":{"enabled":true,"allow-http":true,"dispatch-interval":20,"recovery":{"enabled":true,"node-interval":"2s","stalled-after":"45m","failure-threshold":2,"minimum-age":"5s","maximum-attempts":10,"batch-size":50},"nodes":[{"key":"collector-a","pool":"default","endpoint":"http://127.0.0.1:19100","enabled":true,"service-token":"collector-a-service-token-32chars!!","resolve-token":"collector-a-resolve-token-32chars!!!"},{"key":"collector-b","pool":"default","endpoint":"http://127.0.0.1:19110","enabled":true,"service-token":"collector-b-service-token-32chars!!","resolve-token":"collector-b-resolve-token-32chars!!!"},{"key":"collector-c","pool":"default","endpoint":"http://127.0.0.1:19120","enabled":true,"service-token":"collector-c-service-token-32chars!!","resolve-token":"collector-c-resolve-token-32chars!!!"}]}}}
EOF

write_collector_json() {
  local token="$1"
  local resolve="$2"
  local backend="$3"
  local file="$4"
  cat >"$file" <<EOF
{"collector":{"runtime":{"enabled":true},"http":{"enabled":true,"clients":[{"origin":"rgm","token":"${token}"}]},"credentials":{"enabled":true,"allow-http":true,"origins":[{"origin":"rgm","endpoint":"${backend}","service-token":"${resolve}"}]},"github":{"pacing":{"concurrency":8,"core-interval":"20ms","search-interval":"20ms","graphql-interval":"20ms"}},"execution":{"enabled":true,"allow-http":true,"api-base-url":"http://127.0.0.1:8090","workers":{"metrics":8,"traffic":4,"search":4,"heavy":2,"service":1},"public-sources":{"enabled":true,"anonymous-enabled":true,"anonymous-egress-group":"lt-nat"}},"capacity":{"max-jobs":30000,"max-queue-bytes":134217728},"delivery":{"enabled":true,"allow-http":true,"destinations":[{"ref":"rgm-results","origin":"rgm","endpoint":"${backend}/internal/v1/collector-results"}]}}}
EOF
}

write_collector_json \
  "collector-a-service-token-32chars!!" \
  "collector-a-resolve-token-32chars!!!" \
  "http://127.0.0.1:19080" \
  "$runtime/collector-a.json"
write_collector_json \
  "collector-b-service-token-32chars!!" \
  "collector-b-resolve-token-32chars!!!" \
  "http://127.0.0.1:19080" \
  "$runtime/collector-b.json"
write_collector_json \
  "collector-c-service-token-32chars!!" \
  "collector-c-resolve-token-32chars!!!" \
  "http://127.0.0.1:19082" \
  "$runtime/collector-c.json"

start_backend() {
  local name="$1"
  local port="$2"
  local mgmt="$3"
  stop_pid "$runtime/${name}.pid"
  SPRING_APPLICATION_JSON="$(cat "$runtime/backend.json")" \
  SERVER_PORT="$port" \
  MANAGEMENT_PORT="$mgmt" \
  SPRING_DATASOURCE_URL="$jdbc" \
  SPRING_DATASOURCE_USERNAME=postgres \
  SPRING_DATASOURCE_PASSWORD=postgres \
  LIQUIBASE_USER=postgres \
  LIQUIBASE_PASSWORD=postgres \
  SPRING_LIQUIBASE_ENABLED=true \
  AUTH_PROVIDER=mock \
  AUTH_PRODUCTION=false \
  COLLECTION_PLANNER_ENABLED=false \
  LOGGING_PATTERN_CONSOLE="%d{yyyy-MM-dd'T'HH:mm:ss.SSSXXX} %msg%n" \
  nohup java -Xms128m -Xmx768m -cp "$backend_cp" \
    com.kholodilin.repogrowth.RepoGrowthMonitorApplication \
    >"$runtime/logs/${name}.log" 2>&1 &
  echo $! >"$runtime/${name}.pid"
}

start_collector() {
  local name="$1"
  local port="$2"
  local mgmt="$3"
  local json="$4"
  stop_pid "$runtime/${name}.pid"
  SPRING_APPLICATION_JSON="$(cat "$json")" \
  SERVER_PORT="$port" \
  MANAGEMENT_SERVER_PORT="$mgmt" \
  COLLECTOR_RUNTIME_ENABLED=true \
  COLLECTOR_EXECUTION_ALLOW_HTTP=true \
  COLLECTOR_HTTP_PERMIT_ACTUATOR=true \
  GITHUB_API_BASE_URL="http://127.0.0.1:8090" \
  LOGGING_PATTERN_CONSOLE="%d{yyyy-MM-dd'T'HH:mm:ss.SSSXXX} %msg%n" \
  nohup java -Xms64m -Xmx512m -cp "$collector_cp" \
    com.kholodilin.collector.GitHubCollectorApplication \
    >"$runtime/logs/${name}.log" 2>&1 &
  echo $! >"$runtime/${name}.pid"
}

cat >"$runtime/restart-collector-b.sh" <<EOF
#!/usr/bin/env bash
set -euo pipefail
runtime="$runtime"
if [[ -f "\$runtime/collector-b.pid" ]]; then
  pid="\$(cat "\$runtime/collector-b.pid")"
  kill "\$pid" 2>/dev/null || true
  sleep 2
fi
SPRING_APPLICATION_JSON="\$(cat "\$runtime/collector-b.json")" \\
SERVER_PORT=19110 \\
MANAGEMENT_SERVER_PORT=19111 \\
COLLECTOR_RUNTIME_ENABLED=true \\
COLLECTOR_EXECUTION_ALLOW_HTTP=true \\
COLLECTOR_HTTP_PERMIT_ACTUATOR=true \\
GITHUB_API_BASE_URL=http://127.0.0.1:8090 \\
LOGGING_PATTERN_CONSOLE="%d{yyyy-MM-dd'T'HH:mm:ss.SSSXXX} %msg%n" \\
nohup java -Xms64m -Xmx512m -cp "$collector_cp" \\
  com.kholodilin.collector.GitHubCollectorApplication \\
  >>"\$runtime/logs/collector-b.log" 2>&1 &
echo \$! >"\$runtime/collector-b.pid"
EOF
chmod +x "$runtime/restart-collector-b.sh"

echo "Resetting the load-test database volume rgm_lt_pgdata"
docker rm -f rgm-lt-pg >/dev/null 2>&1 || true
docker volume rm rgm_lt_pgdata >/dev/null 2>&1 || true
docker run -d --name rgm-lt-pg \
  -e POSTGRES_PASSWORD=postgres \
  -e POSTGRES_USER=postgres \
  -e POSTGRES_DB=repogrowth_lt \
  -p 5436:5432 \
  -v rgm_lt_pgdata:/var/lib/postgresql \
  "$pg_image" >/dev/null
for ((i = 1; i <= 40; i++)); do
  if docker exec rgm-lt-pg pg_isready -U postgres -d repogrowth_lt >/dev/null 2>&1; then
    break
  fi
  sleep 1
done

stop_pid "$runtime/journal.pid"
nohup java -cp "$driver_cp" \
  com.kholodilin.repogrowth.collection.integration.StandGithubJournal \
  --port 8090 >"$runtime/logs/journal.log" 2>&1 &
echo $! >"$runtime/journal.pid"
wait_http "$LT_JOURNAL/__stats" 30

echo "Migrating schema"
start_backend backend-a 19080 19081
wait_http "http://127.0.0.1:19081/actuator/health/liveness" 120
stop_pid "$runtime/backend-a.pid"
sleep 2

echo "Seeding populations"
java -cp "$driver_cp" \
  com.kholodilin.repogrowth.collection.integration.CollectorScaleClusterMain \
  --phase seed --jdbc "$jdbc" --db-user postgres --db-password postgres

echo "Starting both backends"
start_backend backend-a 19080 19081
wait_http "http://127.0.0.1:19081/actuator/health/liveness" 120
start_backend backend-b 19082 19083
wait_http "http://127.0.0.1:19083/actuator/health/liveness" 120

echo "Binding credentials"
java -cp "$driver_cp" \
  com.kholodilin.repogrowth.collection.integration.CollectorScaleClusterMain \
  --phase bind --jdbc "$jdbc" --db-user postgres --db-password postgres

echo "Starting three collectors"
start_collector collector-a 19100 19101 "$runtime/collector-a.json"
start_collector collector-b 19110 19111 "$runtime/collector-b.json"
start_collector collector-c 19120 19121 "$runtime/collector-c.json"
wait_http "http://127.0.0.1:19101/actuator/health/liveness" 90
wait_http "http://127.0.0.1:19111/actuator/health/liveness" 90
wait_http "http://127.0.0.1:19121/actuator/health/liveness" 90

scenarios="${1:-${SCENARIOS:-all}}"
echo "Running $scenarios"
java -cp "$driver_cp" \
  com.kholodilin.repogrowth.collection.integration.CollectorScaleClusterMain \
  --phase run \
  --scenario "$scenarios" \
  --jdbc "$jdbc" \
  --db-user postgres \
  --db-password postgres \
  --backend-a http://127.0.0.1:19080 \
  --backend-b http://127.0.0.1:19082 \
  --journal "$LT_JOURNAL" \
  --logs "$runtime/logs/backend-a.log,$runtime/logs/backend-b.log" \
  --restart "$runtime/restart-collector-b.sh" \
  --report-dir "$runtime/reports"
echo "Reports in $runtime/reports"

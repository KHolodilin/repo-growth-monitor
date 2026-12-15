#!/usr/bin/env bash
# Reproducible LT profile runner. Cloud stand URL required.
# Collect mode (TZ §13.2): pass --token and --repo-ids so sloPass can become true.
set -euo pipefail
profile="${1:?profile e.g. LT-01}"
shift || true
stand="${STAND_URL:-}"
token="${ADMIN_BEARER:-${TOKEN:-}}"
repo_ids="${REPO_IDS:-}"
minutes="${SOAK_MINUTES:-5}"
report_dir="${REPORT_DIR:-/tmp/collector-scale}"
mkdir -p "$report_dir"
report="$report_dir/${profile}-$(date -u +%Y%m%dT%H%M%SZ).json"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --stand) stand="$2"; shift 2 ;;
    --token) token="$2"; shift 2 ;;
    --repo-ids) repo_ids="$2"; shift 2 ;;
    --minutes) minutes="$2"; shift 2 ;;
    --report) report="$2"; shift 2 ;;
    *) echo "Unknown arg: $1" >&2; exit 2 ;;
  esac
done

if [[ -z "$stand" ]]; then
  echo "STAND_URL or --stand is required (cloud only; no localhost default)." >&2
  exit 2
fi

root="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$root"

export JAVA_HOME="${JAVA_HOME:-}"
if [[ -z "${JAVA_HOME}" && -d /home/ubuntu/jdk-25 ]]; then
  export JAVA_HOME=/home/ubuntu/jdk-25
fi
export PATH="${JAVA_HOME:+$JAVA_HOME/bin:}${PATH:-/usr/bin}"
export PATH="/tmp/apache-maven-3.9.9/bin:${PATH}"

mvn -B -ntp -pl backend -am -DskipTests package test-compile \
  -Dspotless.check.skip=true -Dspotbugs.skip=true -Dpmd.skip=true \
  -Dcheckstyle.skip=true -Ddependency-check.skip=true -Dpit.skip=true \
  -Djacoco.skip=true >/tmp/collector-scale-build.log

# Load main lives under test-classes (JDK-only JSON writer; no third-party runtime deps).
classes="backend/target/classes"
test_classes="backend/target/test-classes"
args=(--profile "$profile" --stand "$stand" --minutes "$minutes" --report "$report")
if [[ -n "$token" && -n "$repo_ids" ]]; then
  args+=(--token "$token" --repo-ids "$repo_ids")
fi
java -cp "$classes:$test_classes" \
  com.kholodilin.repogrowth.collection.integration.CollectorScaleLoadMain \
  "${args[@]}"

echo "Wrote $report"

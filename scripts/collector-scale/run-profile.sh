#!/usr/bin/env bash
# Reproducible LT profile runner. Cloud stand URL required.
set -euo pipefail
profile="${1:?profile e.g. LT-01}"
shift || true
stand="${STAND_URL:-}"
minutes="${SOAK_MINUTES:-5}"
report_dir="${REPORT_DIR:-/tmp/collector-scale}"
mkdir -p "$report_dir"
report="$report_dir/${profile}-$(date -u +%Y%m%dT%H%M%SZ).json"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --stand) stand="$2"; shift 2 ;;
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

mvn -B -ntp -pl backend -am -DskipTests package \
  -Dspotless.check.skip=true -Dspotbugs.skip=true -Dpmd.skip=true \
  -Dcheckstyle.skip=true -Ddependency-check.skip=true -Dpit.skip=true \
  -Djacoco.skip=true >/tmp/collector-scale-build.log

# Compile the load main alongside tests if packaged under test-classes.
classes="backend/target/classes"
test_classes="backend/target/test-classes"
cp="$(mvn -B -ntp -pl backend -q -DincludeScope=runtime -DforceStdout dependency:build-classpath)"
java -cp "$classes:$test_classes:$cp" \
  com.kholodilin.repogrowth.collection.load.CollectorScaleLoadMain \
  --profile "$profile" --stand "$stand" --minutes "$minutes" --report "$report"

echo "Wrote $report"

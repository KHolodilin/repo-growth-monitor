# Collector scale load runners (LT-01–LT-07)

Reproducible cloud load profiles for collector reliability. These are **not**
`npm run test:scale1000` unless that script is added later — invoke the Java
runner below.

## Profiles

| Id | Profile | Intent |
| --- | --- | --- |
| LT-01 | `1000x1` | 1000 clients × 1 repository |
| LT-02 | `1x1000` | 1 client × 1000 repositories (+ small noise) |
| LT-03 | `uneven-10k` | 1000 clients / ~10k repos uneven |
| LT-04 | `search-topic` | Search/topic fan-out |
| LT-05 | `identities` | Multiple GitHub quota identities |
| LT-06 | `burst-fault` | Burst admission + fault injection |
| LT-07 | `soak` | Extended soak (duration via `--minutes`) |

Do **not** claim 1000×1000 (=1M repos) unless that profile is actually run.

## Run (cloud)

```bash
export JAVA_HOME=… # JDK 25
mvn -B -ntp -pl backend -am -DskipTests package \
  -Dspotless.check.skip=true -Dspotbugs.skip=true -Dpmd.skip=true \
  -Dcheckstyle.skip=true -Ddependency-check.skip=true -Dpit.skip=true
java -cp backend/target/classes:… \
  com.kholodilin.repogrowth.collection.load.CollectorScaleLoadMain \
  --profile LT-01 --stand http://backend:8080 --report /tmp/lt-01.json
```

Convenience wrapper:

```bash
./scripts/collector-scale/run-profile.sh LT-01 --stand "$STAND_URL"
```

Reports include admission/dispatch/apply/recovery timing placeholders and heap
samples. Fail the profile if Stage-A SLOs regress without agreement.

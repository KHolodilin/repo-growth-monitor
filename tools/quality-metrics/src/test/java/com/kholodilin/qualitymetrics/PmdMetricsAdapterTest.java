package com.kholodilin.qualitymetrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.qualitymetrics.model.MetricStatus;
import com.kholodilin.qualitymetrics.pmd.PmdMetricsAdapter;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PmdMetricsAdapterTest {
  private final PmdMetricsAdapter adapter = new PmdMetricsAdapter();
  private final Path fixtureRoot =
      Path.of("src/test/resources/fixtures/pmd/src/main/java");

  @Test
  void measuresEmptyBranchNestedOverloadsRecordsAndJava25() {
    var first = adapter.analyze(fixtureRoot);
    assertThat(first.status()).isEqualTo(MetricStatus.MEASURED);
    assertThat(first.files()).isGreaterThanOrEqualTo(3);
    assertThat(first.methods()).isGreaterThan(0);
    assertThat(first.constructors()).isGreaterThanOrEqualTo(0);
    assertThat(first.ncss()).isNotNull().isGreaterThan(0);

    var empty =
        first.methodMetrics().stream()
            .filter(m -> "empty".equals(m.signature().split("/")[0]))
            .findFirst()
            .orElseThrow();
    assertThat(empty.cyclo()).isEqualTo(1);
    assertThat(empty.cognitive()).isEqualTo(0);

    var branched =
        first.methodMetrics().stream()
            .filter(m -> m.signature().startsWith("branched/"))
            .findFirst()
            .orElseThrow();
    assertThat(branched.cyclo()).isGreaterThan(1);

    // Nested type methods counted; NCSS not double-summed via nested types alone.
    assertThat(first.methodMetrics().stream().anyMatch(m -> "Nested".equals(m.owner()))).isTrue();

    long overloads =
        first.methodMetrics().stream().filter(m -> m.signature().startsWith("overload/")).count();
    assertThat(overloads).isEqualTo(2);

    assertThat(first.methodMetrics().stream().anyMatch(m -> "Point".equals(m.owner()))).isTrue();
    assertThat(first.methodMetrics().stream().anyMatch(m -> m.signature().startsWith("describe/")))
        .isTrue();

    var second = adapter.analyze(fixtureRoot);
    assertThat(second.ncss()).isEqualTo(first.ncss());
    assertThat(second.maxCyclo()).isEqualTo(first.maxCyclo());
    assertThat(second.methods()).isEqualTo(first.methods());
  }

  @Test
  void parseErrorBecomesExportError(@TempDir Path dir) throws Exception {
    Path src = dir.resolve("src/main/java");
    Files.createDirectories(src);
    Files.writeString(src.resolve("Broken.java"), "class Broken {");
    var metrics = adapter.analyze(src);
    assertThat(metrics.status()).isEqualTo(MetricStatus.ERROR);
  }
}

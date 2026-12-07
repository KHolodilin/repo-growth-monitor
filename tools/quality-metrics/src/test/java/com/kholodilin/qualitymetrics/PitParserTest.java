package com.kholodilin.qualitymetrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.qualitymetrics.model.MetricStatus;
import com.kholodilin.qualitymetrics.pit.PitParser;
import com.kholodilin.qualitymetrics.pit.PitPercentage;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class PitParserTest {
  @Test
  void usesDetectedTrueSemanticsAndDistribution() {
    var report =
        new PitParser().parse(Path.of("src/test/resources/fixtures/pit/sample-mutations.xml"));
    assertThat(report.status()).isEqualTo(MetricStatus.MEASURED);
    assertThat(report.total()).isEqualTo(5);
    assertThat(report.detected()).isEqualTo(3);
    assertThat(report.nativeScorePercent()).isEqualTo(60);
    assertThat(report.distribution().get(PitParser.MutationStatus.KILLED)).isEqualTo(3);
    assertThat(report.distribution().get(PitParser.MutationStatus.SURVIVED)).isEqualTo(1);
    assertThat(report.distribution().get(PitParser.MutationStatus.NO_COVERAGE)).isEqualTo(1);
  }

  @Test
  void nativeRoundingBoundaryCases() {
    assertThat(PitPercentage.nativeScore(10, 0)).isEqualTo(0);
    assertThat(PitPercentage.nativeScore(5, 3)).isEqualTo(60);
    assertThat(PitPercentage.nativeScore(500, 298)).isEqualTo(60);
    assertThat(PitPercentage.nativeScore(1000, 999)).isEqualTo(99);
    assertThat(PitPercentage.nativeScore(1000, 1000)).isEqualTo(100);
  }

  @Test
  void partialReportIsErrorNotMeasured() {
    var report =
        new PitParser().parse(Path.of("src/test/resources/fixtures/pit/partial-mutations.xml"));
    assertThat(report.status()).isEqualTo(MetricStatus.ERROR);
    assertThat(report.analysisComplete()).isFalse();
  }

  @Test
  void missingReportIsNotRun() {
    var report = new PitParser().parse(Path.of("src/test/resources/fixtures/pit/missing.xml"));
    assertThat(report.status()).isEqualTo(MetricStatus.NOT_RUN);
  }
}

package com.kholodilin.qualitymetrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.qualitymetrics.model.MetricStatus;
import com.kholodilin.qualitymetrics.pit.PitParser;
import com.kholodilin.qualitymetrics.pit.PitPercentage;
import java.nio.charset.StandardCharsets;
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
    assertThat(report.distribution().get(PitParser.MutationStatus.OTHER)).isEqualTo(0);
    assertThat(report.analysisComplete()).isTrue();
  }

  @Test
  void readsStatusAttributeNotChildElement() throws Exception {
    String xml =
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <mutations>
          <mutation detected="true" status="KILLED"/>
          <mutation detected="false" status="SURVIVED"/>
        </mutations>
        """;
    var report =
        new PitParser().parse(new java.io.ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    assertThat(report.distribution().get(PitParser.MutationStatus.KILLED)).isEqualTo(1);
    assertThat(report.distribution().get(PitParser.MutationStatus.SURVIVED)).isEqualTo(1);
    assertThat(report.distribution().get(PitParser.MutationStatus.OTHER)).isEqualTo(0);
  }

  @Test
  void coverageReportingPartialAttributeIsNotIncompleteAnalysis() throws Exception {
    // Mirrors PIT 1.30.2 XMLReportListener: partial := shouldReportCoverage() (default true).
    String xml =
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <mutations partial="true">
          <mutation detected="true" status="KILLED" numberOfTestsRun="1"/>
          <mutation detected="true" status="KILLED" numberOfTestsRun="1"/>
          <mutation detected="false" status="SURVIVED" numberOfTestsRun="2"/>
          <mutation detected="true" status="TIMED_OUT" numberOfTestsRun="0"/>
        </mutations>
        """;
    var report =
        new PitParser().parse(new java.io.ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    assertThat(report.status()).isEqualTo(MetricStatus.MEASURED);
    assertThat(report.analysisComplete()).isTrue();
    assertThat(report.total()).isEqualTo(4);
    assertThat(report.detected()).isEqualTo(3);
    assertThat(report.nativeScorePercent()).isEqualTo(75);
    assertThat(report.reason()).isNull();
  }

  @Test
  void unfinishedMutantsAreErrorNotMeasured() {
    var report =
        new PitParser().parse(Path.of("src/test/resources/fixtures/pit/partial-mutations.xml"));
    assertThat(report.status()).isEqualTo(MetricStatus.ERROR);
    assertThat(report.analysisComplete()).isFalse();
    assertThat(report.nativeScorePercent()).isNull();
    assertThat(report.reason()).contains("unfinished");
    assertThat(report.distribution().get(PitParser.MutationStatus.STARTED)).isEqualTo(1);
    assertThat(report.distribution().get(PitParser.MutationStatus.NOT_STARTED)).isEqualTo(1);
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
  void missingReportIsNotRun() {
    var report = new PitParser().parse(Path.of("src/test/resources/fixtures/pit/missing.xml"));
    assertThat(report.status()).isEqualTo(MetricStatus.NOT_RUN);
  }

  @Test
  void realGithubCollectorArtifactStyleIsMeasured() throws Exception {
    // Shape from CI artifact after green verify: partial="true" + status attributes.
    String xml =
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <mutations partial="true">
        <mutation detected='true' status='KILLED' numberOfTestsRun='1'/>
        <mutation detected='true' status='KILLED' numberOfTestsRun='1'/>
        <mutation detected='false' status='SURVIVED' numberOfTestsRun='3'/>
        <mutation detected='false' status='NO_COVERAGE' numberOfTestsRun='0'/>
        <mutation detected='true' status='TIMED_OUT' numberOfTestsRun='0'/>
        </mutations>
        """;
    var report =
        new PitParser().parse(new java.io.ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    assertThat(report.status()).isEqualTo(MetricStatus.MEASURED);
    assertThat(report.nativeScorePercent()).isEqualTo(60);
  }
}

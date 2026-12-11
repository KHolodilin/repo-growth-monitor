package com.kholodilin.qualitymetrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.qualitymetrics.jacoco.JacocoParser;
import com.kholodilin.qualitymetrics.model.MetricStatus;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class JacocoParserTest {
  private final JacocoParser parser = new JacocoParser();

  @Test
  void usesTopLevelCountersOnly() throws Exception {
    var bundle =
        parser.parse(
            Path.of("src/test/resources/fixtures/jacoco/simple-report.xml"));
    assertThat(bundle.line().status()).isEqualTo(MetricStatus.MEASURED);
    assertThat(bundle.line().covered()).isEqualTo(7);
    assertThat(bundle.line().missed()).isEqualTo(3);
    assertThat(bundle.branch().covered()).isEqualTo(8);
    assertThat(bundle.branch().missed()).isEqualTo(2);
    // Would be wrong if package/class counters were summed (7+1+1 line covered).
    assertThat(bundle.line().covered()).isNotEqualTo(9);
  }

  @Test
  void missingFileIsErrorNotNoElements() {
    var bundle = parser.parse(Path.of("src/test/resources/fixtures/jacoco/missing.xml"));
    assertThat(bundle.line().status()).isEqualTo(MetricStatus.ERROR);
  }

  @Test
  void corruptedXmlIsError() throws Exception {
    Path bad = Path.of("target/test-jacoco-bad.xml");
    java.nio.file.Files.createDirectories(bad.getParent());
    java.nio.file.Files.writeString(bad, "<not-a-report/>");
    var bundle = parser.parse(bad);
    assertThat(bundle.line().status()).isEqualTo(MetricStatus.ERROR);
  }

  @Test
  void acceptsJacocoDoctypeWithoutFetchingExternalDtd() {
    var bundle =
        parser.parse(Path.of("src/test/resources/fixtures/jacoco/with-doctype.xml"));
    assertThat(bundle.line().status()).isEqualTo(MetricStatus.MEASURED);
    assertThat(bundle.line().covered()).isEqualTo(8);
    assertThat(bundle.line().missed()).isEqualTo(2);
  }
}

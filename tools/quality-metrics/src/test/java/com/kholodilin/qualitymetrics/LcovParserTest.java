package com.kholodilin.qualitymetrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.qualitymetrics.lcov.LcovParser;
import com.kholodilin.qualitymetrics.model.MetricStatus;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class LcovParserTest {
  @Test
  void aggregatesCountersAcrossRecords() {
    var bundle = new LcovParser().parse(Path.of("src/test/resources/fixtures/lcov/sample.info"));
    assertThat(bundle.line().status()).isEqualTo(MetricStatus.MEASURED);
    assertThat(bundle.line().covered()).isEqualTo(2);
    assertThat(bundle.line().missed()).isEqualTo(1);
    assertThat(bundle.branch().covered()).isEqualTo(1);
    assertThat(bundle.branch().missed()).isEqualTo(1);
  }

  @Test
  void zeroDenominatorIsNoElements() throws Exception {
    Path emptyLines = Path.of("target/lcov-zero.info");
    java.nio.file.Files.writeString(
        emptyLines,
        """
        TN:
        SF:src/empty.ts
        LF:0
        LH:0
        BRF:0
        BRH:0
        end_of_record
        """);
    var bundle = new LcovParser().parse(emptyLines);
    assertThat(bundle.line().status()).isEqualTo(MetricStatus.NO_ELEMENTS);
    assertThat(bundle.line().percent()).isNull();
  }
}

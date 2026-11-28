package com.kholodilin.repogrowth.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.api.ApiFailureKind;
import com.kholodilin.repogrowth.common.api.ErrorCode;
import com.kholodilin.repogrowth.common.config.SearchProperties;
import com.kholodilin.repogrowth.common.logging.AppMetrics;
import com.kholodilin.repogrowth.events.service.ReadmeSignificance;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class CoverageEdgesTest {

  @Test
  void defaultsAndMetricsAndReadmeEdges() {
    SearchProperties properties = new SearchProperties(1, 50, null, 0, null);
    assertThat(properties.enrichmentTtl()).isEqualTo(Duration.ofHours(24));
    assertThat(properties.gapLookbackDays()).isEqualTo(30);
    assertThat(properties.activity().activeDays()).isEqualTo(30);
    assertThat(new SearchProperties.Activity(0, 0).lowActivityDays()).isEqualTo(180);

    AppMetrics metrics = new AppMetrics(new SimpleMeterRegistry());
    metrics.recordDuration(metrics.startTimer(), "edge.duration");
    metrics.collectionJobs("ready", () -> 1);

    ApiException caused =
        new ApiException(
            ErrorCode.INTERNAL_ERROR,
            ApiFailureKind.UNAVAILABLE,
            "boom",
            new IllegalStateException("cause"));
    assertThat(caused.code()).isEqualTo(ErrorCode.INTERNAL_ERROR);
    assertThat(caused.kind()).isEqualTo(ApiFailureKind.UNAVAILABLE);

    assertThat(ReadmeSignificance.normalize("  ")).isEmpty();
    assertThat(ReadmeSignificance.significant("", "x".repeat(400))).isTrue();
  }
}

package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.util.WaitVsStallPolicy.Verdict;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** IT08 / U30 — planned WAIT is not stalled; heartbeating worker without progress is. */
class WaitVsStallPolicyTest {
  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
  private static final Duration STALL = Duration.ofSeconds(30);

  @Test
  void futureWakeIsHealthyWait() {
    assertThat(
            WaitVsStallPolicy.classify(
                NOW, NOW.minusSeconds(120), NOW.plusSeconds(60), null, STALL))
        .isEqualTo(Verdict.HEALTHY_WAIT);
  }

  @Test
  void liveLeaseWithFreshProgressIsHealthy() {
    assertThat(
            WaitVsStallPolicy.classify(NOW, NOW.minusSeconds(5), null, NOW.plusSeconds(20), STALL))
        .isEqualTo(Verdict.HEALTHY_RUNNING);
  }

  @Test
  void liveLeaseWithStaleProgressIsStalled() {
    assertThat(
            WaitVsStallPolicy.classify(NOW, NOW.minusSeconds(60), null, NOW.plusSeconds(20), STALL))
        .isEqualTo(Verdict.STALLED);
  }
}

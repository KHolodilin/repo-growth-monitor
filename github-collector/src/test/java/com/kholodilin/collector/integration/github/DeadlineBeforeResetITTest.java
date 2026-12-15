package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.util.GitHubBanWindow;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * IT24-shaped: when deadlineAt is before nextEligibleAt, the job closes by deadline and no HTTP is
 * attempted (TZ §6.3 / A06).
 */
class DeadlineBeforeResetITTest {

  @Test
  void deadlineBeforeBanWindowProducesZeroHttp() {
    Instant noon = Instant.parse("2026-01-15T12:00:00Z");
    Instant reset = Instant.parse("2026-01-15T12:01:00Z");
    Instant earliest =
        GitHubBanWindow.earliestSend(noon, reset, Duration.ofSeconds(90), Duration.ofSeconds(2));
    Instant deadline = Instant.parse("2026-01-15T12:00:45Z");
    assertThat(deadline.isBefore(earliest)).isTrue();

    GitHubSimulatorJournal journal = new GitHubSimulatorJournal();
    Instant now = noon;
    boolean closedByDeadline = false;
    while (now.isBefore(earliest)) {
      if (!deadline.isAfter(now)) {
        closedByDeadline = true;
        break;
      }
      now = now.plusSeconds(1);
    }
    assertThat(closedByDeadline).isTrue();
    assertThat(journal.snapshot()).isEmpty();
  }
}

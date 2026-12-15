package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.service.collection.SearchTaskCollector;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * IT34 / U25 — confirmation HTTP only when previouslyInTop is true or unknown; known prior absence
 * skips the extra read.
 */
class SearchConfirmCountITTest {

  @Test
  void confirmationCountsMatchHistoryRules() {
    AtomicInteger confirms = new AtomicInteger();
    for (Boolean history : new Boolean[] {null, true, false}) {
      if (SearchTaskCollector.shouldConfirmAbsence(job(history))) {
        confirms.incrementAndGet();
      }
    }
    assertThat(confirms.get()).isEqualTo(2);
    assertThat(SearchTaskCollector.shouldConfirmAbsence(job(false))).isFalse();
  }

  private static JobRequest job(Boolean previouslyInTop) {
    return new JobRequest(
        2,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.SEARCH_QUERY,
        new RepositoryTarget("1", "o", "r"),
        LocalDate.parse("2026-12-15"),
        1L,
        new Parameters("q", null, null, 50, null, null, false, previouslyInTop),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        null);
  }
}

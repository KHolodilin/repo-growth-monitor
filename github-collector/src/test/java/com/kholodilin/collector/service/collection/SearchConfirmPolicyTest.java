package com.kholodilin.collector.service.collection;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** U25 — confirmation only when prior history requires it. */
class SearchConfirmPolicyTest {

  @Test
  void unknownHistoryConfirmsSafely() {
    assertThat(SearchTaskCollector.shouldConfirmAbsence(job(null))).isTrue();
  }

  @Test
  void priorInTopConfirms() {
    assertThat(SearchTaskCollector.shouldConfirmAbsence(job(true))).isTrue();
  }

  @Test
  void priorAbsenceOrOutsideLimitSkipsConfirm() {
    assertThat(SearchTaskCollector.shouldConfirmAbsence(job(false))).isFalse();
  }

  @Test
  void confirmationRequestedOnlyForUnknownOrPriorInTop() {
    int confirms = 0;
    for (Boolean history : new Boolean[] {null, true, false}) {
      if (SearchTaskCollector.shouldConfirmAbsence(job(history))) {
        confirms++;
      }
    }
    assertThat(confirms).isEqualTo(2);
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

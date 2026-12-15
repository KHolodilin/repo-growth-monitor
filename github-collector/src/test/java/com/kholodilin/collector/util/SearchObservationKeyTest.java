package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** U20/U24 — search keys ignore tracked repo id; differ on limit/sort/publicOnly. */
class SearchObservationKeyTest {
  @Test
  void sameQueryDifferentTrackedReposShareKey() {
    String a =
        SearchObservationKey.of(
            "api.github.com", "public", search("q language:Java", "111", 50, null, null, true));
    String b =
        SearchObservationKey.of(
            "api.github.com", "public", search("q language:Java", "222", 50, null, null, true));
    assertThat(a).isEqualTo(b);
  }

  @Test
  void differentLimitOrSortDoNotShare() {
    String base =
        SearchObservationKey.of(
            "api.github.com", "public", search("q", "1", 50, null, null, false));
    String limit =
        SearchObservationKey.of(
            "api.github.com", "public", search("q", "1", 30, null, null, false));
    String sort =
        SearchObservationKey.of(
            "api.github.com", "public", search("q", "1", 50, "stars", "desc", false));
    assertThat(base).isNotEqualTo(limit).isNotEqualTo(sort);
  }

  private static JobRequest search(
      String query, String githubId, int limit, String sort, String order, boolean publicOnly) {
    return new JobRequest(
        2,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.SEARCH_QUERY,
        new RepositoryTarget(githubId, "o", "r"),
        LocalDate.parse("2026-12-15"),
        1L,
        new Parameters(query, null, null, limit, sort, order, publicOnly, false),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        null);
  }
}

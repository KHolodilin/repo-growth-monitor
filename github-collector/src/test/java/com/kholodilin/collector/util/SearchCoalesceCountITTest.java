package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * IT33-shaped: 286 logical search jobs with 229 distinct compatible keys → 229 primary reads when
 * no confirmation is required (TZ §7.3 / §13.2).
 */
class SearchCoalesceCountITTest {

  @Test
  void twoHundredEightySixJobsCollapseToTwoHundredTwentyNineKeys() {
    Set<String> keys = new HashSet<>();
    int logical = 0;
    for (int i = 0; i < 229; i++) {
      keys.add(SearchObservationKey.of("api.github.com", "public", job(i, "repo-" + i)));
      logical++;
    }
    for (int i = 0; i < 57; i++) {
      // Same parameters as the first 57, different tracked repos — must share the key.
      keys.add(SearchObservationKey.of("api.github.com", "public", job(i, "dup-" + i)));
      logical++;
    }
    assertThat(logical).isEqualTo(286);
    assertThat(keys).hasSize(229);
  }

  private static JobRequest job(int i, String repo) {
    return new JobRequest(
        2,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.SEARCH_QUERY,
        new RepositoryTarget(Integer.toString(1000 + i), "o", repo),
        LocalDate.parse("2026-12-15"),
        1L,
        new Parameters("q-" + i, null, null, 50 + (i % 3), "stars", "desc", i % 2 == 0, false),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        null);
  }
}

package com.kholodilin.repogrowth.topics.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TopicRankPublicationTest {

  @Test
  void publicTopicDropsUnverifiedRows() {
    RankedRepository visible = rank("1", true);
    RankedRepository hidden = rank("2", false);
    Snapshot snapshot =
        Snapshot.of(
            Instant.parse("2026-12-17T00:00:00Z"),
            true,
            Map.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(visible, hidden),
            2L,
            1);

    List<RankedRepository> published = TopicRankApply.publishableRankings(job(), snapshot);

    assertThat(published).containsExactly(visible);
    assertThat(TopicRankApply.publicScope(job(), snapshot, published)).isFalse();
  }

  private static RankedRepository rank(String id, boolean knownPublic) {
    return new RankedRepository(
        id, "o/r" + id, 1, 1, 0, "o", null, null, null, null, null, null, knownPublic);
  }

  private static JobRequest job() {
    return new JobRequest(
        2,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.TOPIC_WATCH,
        new RepositoryTarget("1", "o", "r"),
        LocalDate.parse("2026-12-17"),
        1L,
        new Parameters(null, "java", null, 50, "stars", "desc", true, false),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"));
  }
}

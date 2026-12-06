package com.kholodilin.repogrowth.traffic.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.common.api.CollectionRunResponses;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJob;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJobStatus;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionRun;
import com.kholodilin.repogrowth.traffic.repository.TrafficCollectionReadJdbcRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TrafficCollectionRunMapperTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 10, 19);
  private static final Instant START = Instant.parse("2026-10-19T06:00:00Z");
  private static final Instant END = Instant.parse("2026-10-19T06:01:00Z");

  private final TrafficCollectionReadJdbcRepository repository =
      mock(TrafficCollectionReadJdbcRepository.class);
  private final TrafficCollectionProbe probe = new TrafficCollectionProbe(repository);

  @Test
  void probeDelegatesToTheReadRepository() {
    TrafficCollectionRun run = run();
    TrafficCollectionJob job = job();
    when(repository.find(13L, TODAY)).thenReturn(Optional.of(run));
    when(repository.latestForRepository(13L)).thenReturn(Optional.of(run));
    when(repository.findByRun(9L)).thenReturn(List.of(job));

    assertThat(probe.find(13L, TODAY)).contains(run);
    assertThat(probe.latestForRepository(13L)).contains(run);
    assertThat(probe.findByRun(9L)).containsExactly(job);
  }

  @Test
  void mapsARunAndItsJobsToTheLastCollectionShape() {
    when(repository.findByRun(9L)).thenReturn(List.of(job()));

    var response = new TrafficCollectionRunMapper(probe).toResponse(run());

    assertThat(response)
        .isEqualTo(
            new CollectionRunResponses.CollectionRunResponse(
                9L,
                13L,
                "2026-10-19",
                "PARTIAL",
                2,
                1,
                1,
                START,
                END,
                List.of(
                    new CollectionRunResponses.CollectionJobResponse(
                        1L, "TRAFFIC", "FAILED", 3, "GITHUB_API_ERROR", "boom", START, END))));
  }

  private static TrafficCollectionRun run() {
    return new TrafficCollectionRun(9L, 13L, TODAY, "PARTIAL", 2, 1, 1, START, END);
  }

  private static TrafficCollectionJob job() {
    return new TrafficCollectionJob(
        1L,
        9L,
        13L,
        TrafficCollectionJob.TRAFFIC,
        TrafficCollectionJobStatus.FAILED,
        3,
        START,
        END,
        "GITHUB_API_ERROR",
        "boom");
  }
}

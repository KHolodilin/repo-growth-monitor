package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.model.CollectionJob;
import com.kholodilin.repogrowth.collection.model.CollectionJobStatus;
import com.kholodilin.repogrowth.collection.model.CollectionJobType;
import com.kholodilin.repogrowth.collection.model.CollectionRun;
import com.kholodilin.repogrowth.collection.model.CollectionRunStatus;
import com.kholodilin.repogrowth.collection.repository.AdminCollectionProgressJdbcRepository;
import com.kholodilin.repogrowth.collection.repository.CollectionJobJdbcRepository;
import com.kholodilin.repogrowth.collection.repository.CollectionRequests;
import com.kholodilin.repogrowth.collection.repository.CollectionRunJdbcRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CollectionStatusServiceTest {

  @Mock RepositoryService repositories;
  @Mock CollectionRunJdbcRepository runs;
  @Mock CollectionJobJdbcRepository jobs;
  @Mock CollectionRequests requests;
  @Mock AdminCollectionProgressJdbcRepository progress;

  CollectionStatusService service;
  Repository publicRepo;
  Repository privateRepo;

  @BeforeEach
  void setUp() {
    service = new CollectionStatusService(repositories, runs, jobs, requests, progress);
    lenient()
        .when(requests.activeRequest(org.mockito.ArgumentMatchers.anyLong()))
        .thenReturn(List.of());
    lenient()
        .when(progress.activeTasks(org.mockito.ArgumentMatchers.anyList()))
        .thenReturn(List.of());
    lenient()
        .when(progress.latestFinishedRequests(org.mockito.ArgumentMatchers.anyList()))
        .thenReturn(List.of());
    Instant now = Instant.parse("2026-11-10T06:00:00Z");
    publicRepo =
        new Repository(
            13L,
            99L,
            1L,
            "outbox",
            "acme/outbox",
            "d",
            "PUBLIC",
            "main",
            "Java",
            false,
            false,
            21,
            0,
            16,
            1,
            7,
            true,
            now,
            now,
            now,
            now,
            null,
            null,
            now,
            now);
    privateRepo =
        new Repository(
            14L,
            100L,
            1L,
            "secret",
            "acme/secret",
            "d",
            "PRIVATE",
            "main",
            "Java",
            false,
            false,
            1,
            0,
            0,
            0,
            1,
            true,
            now,
            now,
            now,
            now,
            null,
            null,
            now,
            now);
  }

  @Test
  void adminSeesPrivateReposAndOwnerFilterNarrowsRows() {
    when(repositories.tracked()).thenReturn(List.of(publicRepo, privateRepo));
    Instant sync = Instant.parse("2026-11-10T05:00:00Z");
    LocalDate day = LocalDate.of(2026, 11, 10);
    CollectionRun run =
        new CollectionRun(9L, 13L, day, CollectionRunStatus.RUNNING, 1, 0, 0, sync, null);
    when(runs.latestPerTrackedRepository()).thenReturn(List.of(run));
    when(runs.latestCompletedAt(Set.of(13L, 14L))).thenReturn(sync);
    when(jobs.findByRunIds(List.of(9L)))
        .thenReturn(
            List.of(
                new CollectionJob(
                    1L,
                    9L,
                    13L,
                    CollectionJobType.TRAFFIC,
                    day,
                    CollectionJobStatus.RUNNING,
                    1,
                    null,
                    null,
                    null,
                    sync,
                    null,
                    null,
                    null)));

    var all = service.status(null, Set.of(1L));
    assertThat(all.repositories()).hasSize(2);
    assertThat(all.lastSyncAt()).isEqualTo(sync);
    assertThat(all.repositories().getFirst().jobs()).hasSize(1);

    assertThat(service.status("Acme", Set.of(1L)).repositories()).hasSize(2);
    assertThat(service.status("  ", Set.of(1L)).repositories()).hasSize(2);
    assertThat(service.status("other", Set.of(1L)).repositories()).isEmpty();
  }

  @Test
  void anonymousCallersCannotReadAnyCollectionStatus() {
    var status = service.status(null, Set.of());
    assertThat(status.repositories()).isEmpty();
    assertThat(status.lastSyncAt()).isNull();
    verifyNoInteractions(repositories, runs, jobs);
  }

  @Test
  void adminStatusKeepsOnlyManageableOwnersNeverForeignSeeded() {
    Instant now = Instant.parse("2026-11-10T06:00:00Z");
    Repository northstar =
        new Repository(
            101L,
            1001L,
            10L,
            "pulse",
            "northstar/pulse",
            "d",
            "PUBLIC",
            "main",
            "Java",
            false,
            false,
            1,
            0,
            0,
            0,
            0,
            true,
            now,
            now,
            now,
            now,
            null,
            null,
            now,
            now);
    Repository quasar =
        new Repository(
            102L,
            1002L,
            11L,
            "beacon",
            "quasar/beacon",
            "d",
            "PUBLIC",
            "main",
            "Java",
            false,
            false,
            1,
            0,
            0,
            0,
            0,
            true,
            now,
            now,
            now,
            now,
            null,
            null,
            now,
            now);
    Repository atlas =
        new Repository(
            199L,
            1099L,
            99L,
            "seed-fixture",
            "atlas/seed-fixture",
            "d",
            "PUBLIC",
            "main",
            "Java",
            false,
            false,
            1,
            0,
            0,
            0,
            0,
            true,
            now,
            now,
            now,
            now,
            null,
            null,
            now,
            now);
    when(repositories.tracked()).thenReturn(List.of(northstar, quasar, atlas));
    when(runs.latestPerTrackedRepository()).thenReturn(List.of());
    when(jobs.findByRunIds(List.of())).thenReturn(List.of());

    var scoped = service.status(null, Set.of(10L, 11L));
    assertThat(scoped.repositories())
        .extracting(r -> r.fullName())
        .containsExactly("northstar/pulse", "quasar/beacon");
    assertThat(service.status("atlas", Set.of(10L, 11L)))
        .isEqualTo(service.status("atlas", Set.of()));
  }

  @Test
  void activeCollectionRequestSurfacesAsRunningEvenWhenTheLatestRunFinished() {
    Instant sync = Instant.parse("2026-11-10T05:00:00Z");
    LocalDate day = LocalDate.of(2026, 11, 10);
    when(repositories.tracked()).thenReturn(List.of(publicRepo));
    when(runs.latestPerTrackedRepository())
        .thenReturn(
            List.of(
                new CollectionRun(9L, 13L, day, CollectionRunStatus.PARTIAL, 1, 5, 0, sync, sync)));
    when(runs.latestCompletedAt(Set.of(13L))).thenReturn(sync);
    when(jobs.findByRunIds(List.of(9L))).thenReturn(List.of());
    when(requests.activeRequest(13L))
        .thenReturn(
            List.of(
                new com.kholodilin.repogrowth.collection.model.ActiveRequestScheduleRow(99L, day)));

    var status = service.status(null, Set.of(1L));
    assertThat(status.repositories()).hasSize(1);
    assertThat(status.repositories().getFirst().collectionStatus()).isEqualTo("RUNNING");
  }

  @Test
  void activeRequestHidesFinishedRunFailuresUntilTheNewRunStarts() {
    Instant sync = Instant.parse("2026-11-10T05:00:00Z");
    LocalDate day = LocalDate.of(2026, 11, 10);
    when(repositories.tracked()).thenReturn(List.of(publicRepo));
    when(runs.latestPerTrackedRepository())
        .thenReturn(
            List.of(
                new CollectionRun(9L, 13L, day, CollectionRunStatus.PARTIAL, 1, 5, 0, sync, sync)));
    when(runs.latestCompletedAt(Set.of(13L))).thenReturn(sync);
    when(jobs.findByRunIds(List.of(9L)))
        .thenReturn(
            List.of(
                new CollectionJob(
                    1L,
                    9L,
                    13L,
                    CollectionJobType.TRAFFIC,
                    day,
                    CollectionJobStatus.FAILED,
                    1,
                    null,
                    null,
                    null,
                    sync,
                    sync,
                    "SOURCE_UNAVAILABLE",
                    "Collection failed after bounded retries")));
    when(requests.activeRequest(13L))
        .thenReturn(
            List.of(
                new com.kholodilin.repogrowth.collection.model.ActiveRequestScheduleRow(99L, day)));

    var status = service.status(null, Set.of(1L));
    assertThat(status.repositories()).hasSize(1);
    assertThat(status.repositories().getFirst().collectionStatus()).isEqualTo("RUNNING");
    assertThat(status.repositories().getFirst().jobs()).isEmpty();
  }

  @Test
  void missingRunReportsNullStatusAndNoJobs() {
    when(repositories.tracked()).thenReturn(List.of(publicRepo));
    when(runs.latestPerTrackedRepository()).thenReturn(List.of());
    when(runs.latestCompletedAt(Set.of(13L))).thenReturn(null);
    when(jobs.findByRunIds(List.of())).thenReturn(List.of());

    var status = service.status(null, Set.of(1L));
    assertThat(status.repositories()).hasSize(1);
    assertThat(status.repositories().getFirst().collectionStatus()).isNull();
    assertThat(status.repositories().getFirst().jobs()).isEmpty();
  }

  @Test
  void finishedRunWithoutAnActiveRequestKeepsItsStoredStatus() {
    Instant sync = Instant.parse("2026-11-10T05:00:00Z");
    LocalDate day = LocalDate.of(2026, 11, 10);
    when(repositories.tracked()).thenReturn(List.of(publicRepo));
    when(runs.latestPerTrackedRepository())
        .thenReturn(
            List.of(
                new CollectionRun(9L, 13L, day, CollectionRunStatus.SUCCESS, 1, 5, 0, sync, sync)));
    when(runs.latestCompletedAt(Set.of(13L))).thenReturn(sync);
    when(jobs.findByRunIds(List.of(9L)))
        .thenReturn(
            List.of(
                new CollectionJob(
                    1L,
                    9L,
                    13L,
                    CollectionJobType.TRAFFIC,
                    day,
                    CollectionJobStatus.SUCCESS,
                    1,
                    null,
                    null,
                    null,
                    sync,
                    sync,
                    null,
                    null)));

    var status = service.status(null, Set.of(1L));
    assertThat(status.repositories().getFirst().collectionStatus()).isEqualTo("SUCCESS");
    assertThat(status.repositories().getFirst().jobs()).hasSize(1);
  }

  @Test
  void liveRunKeepsJobRowsWhileACollectionRequestIsActive() {
    Instant sync = Instant.parse("2026-11-10T05:00:00Z");
    LocalDate day = LocalDate.of(2026, 11, 10);
    when(repositories.tracked()).thenReturn(List.of(publicRepo));
    when(runs.latestPerTrackedRepository())
        .thenReturn(
            List.of(
                new CollectionRun(9L, 13L, day, CollectionRunStatus.PLANNED, 1, 0, 0, sync, null)));
    when(runs.latestCompletedAt(Set.of(13L))).thenReturn(sync);
    when(jobs.findByRunIds(List.of(9L)))
        .thenReturn(
            List.of(
                new CollectionJob(
                    1L,
                    9L,
                    13L,
                    CollectionJobType.TRAFFIC,
                    day,
                    CollectionJobStatus.READY,
                    1,
                    null,
                    null,
                    null,
                    sync,
                    null,
                    null,
                    null)));
    when(requests.activeRequest(13L))
        .thenReturn(
            List.of(
                new com.kholodilin.repogrowth.collection.model.ActiveRequestScheduleRow(99L, day)));

    var status = service.status(null, Set.of(1L));
    assertThat(status.repositories().getFirst().collectionStatus()).isEqualTo("RUNNING");
    assertThat(status.repositories().getFirst().jobs()).hasSize(1);
  }

  @Test
  void runningRunKeepsJobRowsWhileACollectionRequestIsActive() {
    Instant sync = Instant.parse("2026-11-10T05:00:00Z");
    LocalDate day = LocalDate.of(2026, 11, 10);
    when(repositories.tracked()).thenReturn(List.of(publicRepo));
    when(runs.latestPerTrackedRepository())
        .thenReturn(
            List.of(
                new CollectionRun(9L, 13L, day, CollectionRunStatus.RUNNING, 1, 0, 0, sync, null)));
    when(runs.latestCompletedAt(Set.of(13L))).thenReturn(sync);
    when(jobs.findByRunIds(List.of(9L)))
        .thenReturn(
            List.of(
                new CollectionJob(
                    1L,
                    9L,
                    13L,
                    CollectionJobType.TRAFFIC,
                    day,
                    CollectionJobStatus.RUNNING,
                    1,
                    null,
                    null,
                    null,
                    sync,
                    null,
                    null,
                    null)));
    when(requests.activeRequest(13L))
        .thenReturn(
            List.of(
                new com.kholodilin.repogrowth.collection.model.ActiveRequestScheduleRow(99L, day)));

    var status = service.status(null, Set.of(1L));
    assertThat(status.repositories().getFirst().collectionStatus()).isEqualTo("RUNNING");
    assertThat(status.repositories().getFirst().jobs()).hasSize(1);
  }

  @Test
  void newerFinishedRequestReplacesAnOlderSuccessfulRun() {
    when(repositories.tracked()).thenReturn(List.of(publicRepo));
    LocalDate yesterday = LocalDate.of(2026, 11, 9);
    Instant sync = Instant.parse("2026-11-09T05:00:00Z");
    when(runs.latestPerTrackedRepository())
        .thenReturn(
            List.of(
                new CollectionRun(
                    9L, 13L, yesterday, CollectionRunStatus.SUCCESS, 1, 1, 0, sync, sync)));
    when(runs.latestCompletedAt(Set.of(13L))).thenReturn(sync);
    when(jobs.findByRunIds(List.of(9L))).thenReturn(List.of());
    when(progress.latestFinishedRequests(org.mockito.ArgumentMatchers.anyList()))
        .thenReturn(
            List.of(
                new com.kholodilin.repogrowth.collection.model.LatestRequestOutcome(
                    13L, LocalDate.of(2026, 11, 10), "CANCELLED", "LOST_CALLBACK")));

    var status = service.status(null, Set.of(1L));

    assertThat(status.repositories().getFirst().collectionStatus()).isEqualTo("CANCELLED");
    assertThat(status.repositories().getFirst().jobs().getFirst().errorMessage())
        .isEqualTo("LOST_CALLBACK");
  }

  @Test
  void activeTaskReasonIsVisible() {
    Instant sync = Instant.parse("2026-11-10T05:00:00Z");
    LocalDate day = LocalDate.of(2026, 11, 10);
    when(repositories.tracked()).thenReturn(List.of(publicRepo));
    when(runs.latestPerTrackedRepository())
        .thenReturn(
            List.of(
                new CollectionRun(9L, 13L, day, CollectionRunStatus.RUNNING, 1, 0, 0, sync, null)));
    when(runs.latestCompletedAt(Set.of(13L))).thenReturn(sync);
    when(jobs.findByRunIds(List.of(9L))).thenReturn(List.of());
    when(requests.activeRequest(13L))
        .thenReturn(
            List.of(
                new com.kholodilin.repogrowth.collection.model.ActiveRequestScheduleRow(99L, day)));
    when(progress.activeTasks(org.mockito.ArgumentMatchers.anyList()))
        .thenReturn(
            List.of(
                new com.kholodilin.repogrowth.collection.model.AdminCollectionTask(
                    13L, "STATS", "RETRY", "RATE_LIMIT")));

    var status = service.status(null, Set.of(1L));

    assertThat(status.repositories().getFirst().jobs().getFirst().errorMessage())
        .isEqualTo("RATE_LIMIT");
  }
}

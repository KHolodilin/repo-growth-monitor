package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.model.RepositoryVisibility;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.model.CollectionJob;
import com.kholodilin.repogrowth.collection.model.CollectionRun;
import com.kholodilin.repogrowth.collection.repository.CollectionJobJdbcRepository;
import com.kholodilin.repogrowth.collection.repository.CollectionRunJdbcRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Compact collection status for header polling — replaces full dashboard reads for Layout progress.
 */
@Service
public class CollectionStatusService {

  private final RepositoryService repositories;
  private final CollectionRunJdbcRepository runs;
  private final CollectionJobJdbcRepository jobs;

  public CollectionStatusService(
      RepositoryService repositories,
      CollectionRunJdbcRepository runs,
      CollectionJobJdbcRepository jobs) {
    this.repositories = repositories;
    this.runs = runs;
    this.jobs = jobs;
  }

  /**
   * @param manageableOwnerIds when non-null (admin callers), only repositories whose {@code
   *     ownerId} is in this set appear — foreign seeded owners never inflate Collect progress
   */
  public CollectionStatusResponse status(
      String ownerLogin, boolean includePrivate, Set<Long> manageableOwnerIds) {
    List<Repository> tracked = visibleTracked(repositories.tracked(), includePrivate);
    if (manageableOwnerIds != null) {
      tracked =
          tracked.stream().filter(repo -> manageableOwnerIds.contains(repo.ownerId())).toList();
    }
    if (ownerLogin != null && !ownerLogin.isBlank()) {
      String needle = ownerLogin.trim().toLowerCase(Locale.ROOT) + "/";
      tracked =
          tracked.stream()
              .filter(repo -> repo.fullName().toLowerCase(Locale.ROOT).startsWith(needle))
              .toList();
    }
    Map<Long, CollectionRun> runByRepo =
        runs.latestPerTrackedRepository().stream()
            .collect(Collectors.toMap(CollectionRun::repositoryId, run -> run, (a, b) -> a));
    List<Long> runIds = runByRepo.values().stream().map(CollectionRun::id).distinct().toList();
    Map<Long, List<CollectionJob>> jobsByRun =
        jobs.findByRunIds(runIds).stream()
            .collect(Collectors.groupingBy(CollectionJob::collectionRunId));
    Instant lastSync = runs.latestCompletedAtForTracked();
    List<RepositoryStatus> rows = new ArrayList<>();
    for (Repository repository : tracked) {
      CollectionRun run = runByRepo.get(repository.id());
      List<JobStatus> jobStatuses =
          run == null
              ? List.of()
              : jobsByRun.getOrDefault(run.id(), List.of()).stream()
                  .map(job ->
                      new JobStatus(job.jobType().name(), job.status().name(), job.errorMessage()))
                  .toList();
      rows.add(
          new RepositoryStatus(
              repository.id(),
              repository.fullName(),
              run == null ? null : run.status().name(),
              jobStatuses));
    }
    return new CollectionStatusResponse(lastSync, rows);
  }

  private static List<Repository> visibleTracked(List<Repository> tracked, boolean includePrivate) {
    if (includePrivate) {
      return tracked;
    }
    return tracked.stream()
        .filter(repository -> RepositoryVisibility.isPublic(repository.visibility()))
        .toList();
  }

  public record CollectionStatusResponse(Instant lastSyncAt, List<RepositoryStatus> repositories) {}

  public record RepositoryStatus(
      long id, String fullName, String collectionStatus, List<JobStatus> jobs) {}

  public record JobStatus(String jobType, String status, String errorMessage) {}
}

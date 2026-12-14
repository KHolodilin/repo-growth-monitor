package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.model.CollectionJob;
import com.kholodilin.repogrowth.collection.model.CollectionRun;
import com.kholodilin.repogrowth.collection.model.CollectionRunStatus;
import com.kholodilin.repogrowth.collection.repository.CollectionJobJdbcRepository;
import com.kholodilin.repogrowth.collection.repository.CollectionRequests;
import com.kholodilin.repogrowth.collection.repository.CollectionRunJdbcRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Compact collection status for header polling — replaces full dashboard reads for Layout progress.
 */
@RequiredArgsConstructor
@Service
public class CollectionStatusService {

  private final RepositoryService repositories;
  private final CollectionRunJdbcRepository runs;
  private final CollectionJobJdbcRepository jobs;
  private final CollectionRequests requests;

  public CollectionStatusResponse status(String ownerLogin, Set<Long> manageableOwnerIds) {
    if (manageableOwnerIds.isEmpty()) {
      return emptyStatus();
    }
    List<Repository> tracked = trackedFor(ownerLogin, manageableOwnerIds);
    if (tracked.isEmpty()) {
      return emptyStatus();
    }
    Set<Long> repositoryIds = tracked.stream().map(Repository::id).collect(Collectors.toSet());
    Map<Long, CollectionRun> runByRepo =
        runs.latestPerTrackedRepository().stream()
            .filter(run -> repositoryIds.contains(run.repositoryId()))
            .collect(Collectors.toMap(CollectionRun::repositoryId, run -> run, (a, b) -> a));
    List<Long> runIds = runByRepo.values().stream().map(CollectionRun::id).distinct().toList();
    Map<Long, List<CollectionJob>> jobsByRun =
        jobs.findByRunIds(runIds).stream()
            .collect(Collectors.groupingBy(CollectionJob::collectionRunId));
    Instant lastSync = runs.latestCompletedAt(repositoryIds);
    List<RepositoryStatus> rows = new ArrayList<>();
    for (Repository repository : tracked) {
      rows.add(row(repository, runByRepo, jobsByRun));
    }
    return new CollectionStatusResponse(lastSync, rows);
  }

  private List<Repository> trackedFor(String ownerLogin, Set<Long> manageableOwnerIds) {
    List<Repository> tracked =
        repositories.tracked().stream()
            .filter(repo -> manageableOwnerIds.contains(repo.ownerId()))
            .toList();
    if (ownerLogin == null || ownerLogin.isBlank()) {
      return tracked;
    }
    String needle = ownerLogin.trim().toLowerCase(Locale.ROOT) + "/";
    return tracked.stream()
        .filter(repo -> repo.fullName().toLowerCase(Locale.ROOT).startsWith(needle))
        .toList();
  }

  private RepositoryStatus row(
      Repository repository,
      Map<Long, CollectionRun> runByRepo,
      Map<Long, List<CollectionJob>> jobsByRun) {
    CollectionRun run = runByRepo.get(repository.id());
    boolean active = !requests.activeRequest(repository.id()).isEmpty();
    return new RepositoryStatus(
        repository.id(),
        repository.fullName(),
        collectionStatus(run, active),
        jobStatuses(run, active, jobsByRun));
  }

  private static String collectionStatus(CollectionRun run, boolean active) {
    if (active) {
      return CollectionRunStatus.RUNNING.name();
    }
    if (run == null) {
      return null;
    }
    return run.status().name();
  }

  private static List<JobStatus> jobStatuses(
      CollectionRun run, boolean active, Map<Long, List<CollectionJob>> jobsByRun) {
    if (run == null) {
      return List.of();
    }
    if (active && !liveRun(run)) {
      return List.of();
    }
    return jobsByRun.getOrDefault(run.id(), List.of()).stream()
        .map(job -> new JobStatus(job.jobType().name(), job.status().name(), job.errorMessage()))
        .toList();
  }

  private static boolean liveRun(CollectionRun run) {
    return run.status() == CollectionRunStatus.RUNNING
        || run.status() == CollectionRunStatus.PLANNED;
  }

  private static CollectionStatusResponse emptyStatus() {
    return new CollectionStatusResponse(null, List.of());
  }

  public record CollectionStatusResponse(Instant lastSyncAt, List<RepositoryStatus> repositories) {}

  public record RepositoryStatus(
      long id, String fullName, String collectionStatus, List<JobStatus> jobs) {}

  public record JobStatus(String jobType, String status, String errorMessage) {}
}

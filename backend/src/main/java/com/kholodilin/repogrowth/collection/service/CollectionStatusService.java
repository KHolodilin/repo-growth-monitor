package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.model.AdminCollectionTask;
import com.kholodilin.repogrowth.collection.model.CollectionJob;
import com.kholodilin.repogrowth.collection.model.CollectionRun;
import com.kholodilin.repogrowth.collection.model.CollectionRunStatus;
import com.kholodilin.repogrowth.collection.model.LatestRequestOutcome;
import com.kholodilin.repogrowth.collection.repository.AdminCollectionProgressJdbcRepository;
import com.kholodilin.repogrowth.collection.repository.CollectionJobJdbcRepository;
import com.kholodilin.repogrowth.collection.repository.CollectionRequests;
import com.kholodilin.repogrowth.collection.repository.CollectionRunJdbcRepository;
import com.kholodilin.repogrowth.collection.util.AdminCollectionJobMapping;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Compact collection status for header polling — replaces full dashboard reads for Layout progress.
 * Surfaces WAITING when every unfinished task on the ACTIVE request is queued (TZ §8.3).
 */
@RequiredArgsConstructor
@Service
public class CollectionStatusService {

  private static final Set<String> BASE_TYPES =
      Set.of(
          "STATS",
          "REPOSITORY_STATS",
          "TRAFFIC",
          "REFERRERS",
          "POPULAR_PATHS",
          "GROWTH_EVENTS",
          "LANGUAGES");
  private static final Set<String> SEARCH_TOPIC_TYPES = Set.of("SEARCH_QUERY", "TOPIC_WATCH");

  private final RepositoryService repositories;
  private final CollectionRunJdbcRepository runs;
  private final CollectionJobJdbcRepository jobs;
  private final CollectionRequests requests;
  private final AdminCollectionProgressJdbcRepository progress;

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
    Map<Long, List<AdminCollectionTask>> activeByRepo =
        progress.activeTasks(List.copyOf(repositoryIds)).stream()
            .collect(
                Collectors.groupingBy(
                    AdminCollectionTask::repositoryId, LinkedHashMap::new, Collectors.toList()));
    Map<Long, LatestRequestOutcome> finishedByRepo =
        progress.latestFinishedRequests(List.copyOf(repositoryIds)).stream()
            .collect(
                Collectors.toMap(
                    LatestRequestOutcome::repositoryId, row -> row, (left, right) -> left));
    Instant lastSync = runs.latestCompletedAt(repositoryIds);
    List<RepositoryStatus> rows = new ArrayList<>();
    for (Repository repository : tracked) {
      rows.add(row(repository, runByRepo, jobsByRun, activeByRepo, finishedByRepo));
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
      Map<Long, List<CollectionJob>> jobsByRun,
      Map<Long, List<AdminCollectionTask>> activeByRepo,
      Map<Long, LatestRequestOutcome> finishedByRepo) {
    CollectionRun run = runByRepo.get(repository.id());
    boolean active = !requests.activeRequest(repository.id()).isEmpty();
    List<AdminCollectionTask> activeTasks = activeByRepo.getOrDefault(repository.id(), List.of());
    LatestRequestOutcome finished = finishedByRepo.get(repository.id());
    if (!active && replacesRun(run, finished)) {
      String status = requestStatus(finished.state());
      String reason =
          finished.reason() == null || finished.reason().isBlank()
              ? finished.state()
              : finished.reason();
      return new RepositoryStatus(
          repository.id(),
          repository.fullName(),
          status,
          List.of(new JobStatus("REQUEST", status, reason)),
          new ProgressSplit(0, 0, 0, 0));
    }
    List<JobStatus> jobStatuses =
        active && !activeTasks.isEmpty()
            ? mapActiveTasks(activeTasks)
            : jobStatuses(run, active, jobsByRun);
    return new RepositoryStatus(
        repository.id(),
        repository.fullName(),
        collectionStatus(run, active, jobStatuses, activeTasks),
        jobStatuses,
        progressSplit(activeTasks));
  }

  private static boolean replacesRun(CollectionRun run, LatestRequestOutcome finished) {
    if (finished == null || finished.businessDate() == null) {
      return false;
    }
    if (run == null || finished.businessDate().isAfter(run.businessDate())) {
      return true;
    }
    return finished.businessDate().equals(run.businessDate())
        && ("FAILED".equals(finished.state()) || "CANCELLED".equals(finished.state()))
        && run.status() == CollectionRunStatus.SUCCESS;
  }

  private static String requestStatus(String state) {
    if ("SUCCEEDED".equals(state)) {
      return "SUCCESS";
    }
    return state == null ? "FAILED" : state;
  }

  private static List<JobStatus> mapActiveTasks(List<AdminCollectionTask> activeTasks) {
    return activeTasks.stream()
        .map(task ->
            new JobStatus(
                AdminCollectionJobMapping.jobType(task.taskType()),
                AdminCollectionJobMapping.status(task.state()),
                reasonFor(task)))
        .toList();
  }

  private static String reasonFor(AdminCollectionTask task) {
    if (task.reason() != null && !task.reason().isBlank()) {
      return task.reason();
    }
    return task.state();
  }

  private static String collectionStatus(
      CollectionRun run,
      boolean active,
      List<JobStatus> jobStatuses,
      List<AdminCollectionTask> activeTasks) {
    if (active) {
      if (allWaiting(jobStatuses, activeTasks)) {
        return "WAITING";
      }
      if (isPartial(jobStatuses, activeTasks)) {
        return "PARTIAL";
      }
      return CollectionRunStatus.RUNNING.name();
    }
    if (run == null) {
      return null;
    }
    return run.status().name();
  }

  private static boolean allWaiting(
      List<JobStatus> jobStatuses, List<AdminCollectionTask> activeTasks) {
    if (jobStatuses.isEmpty() && activeTasks.isEmpty()) {
      return false;
    }
    boolean anyUnfinished = false;
    for (JobStatus job : jobStatuses) {
      if (isTerminalJob(job.status())) {
        continue;
      }
      anyUnfinished = true;
      if (!isWaitingOrPlanned(job.status())) {
        return false;
      }
    }
    return anyUnfinished;
  }

  private static boolean isTerminalJob(String status) {
    return "SUCCESS".equals(status)
        || "SUCCEEDED".equals(status)
        || "FAILED".equals(status)
        || "CANCELLED".equals(status);
  }

  private static boolean isWaitingOrPlanned(String status) {
    return "WAITING".equals(status) || "PLANNED".equals(status);
  }

  private static boolean isPartial(
      List<JobStatus> jobStatuses, List<AdminCollectionTask> activeTasks) {
    if (jobStatuses.isEmpty()) {
      return false;
    }
    boolean anySuccess = jobStatuses.stream().anyMatch(j -> "SUCCESS".equals(j.status()));
    boolean anyFailed =
        jobStatuses.stream()
            .anyMatch(j -> "FAILED".equals(j.status()) || "CANCELLED".equals(j.status()));
    boolean anyOpen =
        jobStatuses.stream()
            .anyMatch(j ->
                !"SUCCESS".equals(j.status())
                    && !"FAILED".equals(j.status())
                    && !"CANCELLED".equals(j.status()));
    return anySuccess && (anyFailed || anyOpen) && !activeTasks.isEmpty();
  }

  private static ProgressSplit progressSplit(List<AdminCollectionTask> activeTasks) {
    int baseDone = 0;
    int baseTotal = 0;
    int searchDone = 0;
    int searchTotal = 0;
    for (AdminCollectionTask task : activeTasks) {
      String mapped = AdminCollectionJobMapping.jobType(task.taskType());
      boolean done = AdminCollectionJobMapping.succeeded(task.state());
      if (BASE_TYPES.contains(mapped) || BASE_TYPES.contains(task.taskType())) {
        baseTotal++;
        if (done) {
          baseDone++;
        }
      } else if (SEARCH_TOPIC_TYPES.contains(mapped)
          || SEARCH_TOPIC_TYPES.contains(task.taskType())) {
        searchTotal++;
        if (done) {
          searchDone++;
        }
      }
    }
    return new ProgressSplit(baseDone, baseTotal, searchDone, searchTotal);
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
      long id,
      String fullName,
      String collectionStatus,
      List<JobStatus> jobs,
      ProgressSplit progress) {
    public RepositoryStatus(
        long id, String fullName, String collectionStatus, List<JobStatus> jobs) {
      this(id, fullName, collectionStatus, jobs, new ProgressSplit(0, 0, 0, 0));
    }
  }

  public record JobStatus(String jobType, String status, String errorMessage) {}

  /** Split base repository tasks vs Search/Topics readiness (TZ §8.3). */
  public record ProgressSplit(int baseDone, int baseTotal, int searchDone, int searchTotal) {}
}

package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.integration.github.AssignedGithubClient;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.IncompleteObservationException;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.model.github.RepositoryPage;
import com.kholodilin.collector.model.github.TrafficSeries;
import com.kholodilin.collector.service.ObservationCheckpoint;
import java.util.ArrayList;
import java.util.List;

/** Collects CHECK_GITHUB_ACCESS observations into a draft. */
final class AccessCheckCollector {
  private final ObservationCheckpoint checkpoint;
  private final AssignedGithubClient github;

  AccessCheckCollector(ObservationCheckpoint checkpoint, AssignedGithubClient github) {
    this.checkpoint = checkpoint;
    this.github = github;
  }

  void collect(CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    String ownerLogin = job.parameters().query();
    List<RepositoryObservation> owned = ownedRepositories(context, origin, job, ownerLogin);
    if (owned.isEmpty()) {
      draft.accessCheck =
          new CollectorProtocol.AccessCheckObservation(
              "NO_REPOS", "Token accepted. Traffic access has not been checked yet.", 0, 0, true);
      return;
    }
    ProbeResult probe = probeTraffic(context, origin, job, owned);
    if (probe.rejected() != null) {
      draft.accessCheck = probe.rejected();
      return;
    }
    draft.accessCheck = classify(probe);
  }

  private List<RepositoryObservation> ownedRepositories(
      CollectionContext context, String origin, JobRequest job, String ownerLogin) {
    List<RepositoryObservation> owned = new ArrayList<>();
    RepositoryPage last = null;
    for (int page = 1; page <= github.maximumPages(); page++) {
      int current = page;
      RepositoryPage slice =
          checkpoint.get(
              context,
              "access-check-repos:" + current,
              RepositoryPage.class,
              () -> github.accessibleRepositoriesPage(origin, job, current));
      last = slice;
      for (RepositoryObservation item : slice.items()) {
        if (item.owner() != null && item.owner().login().equalsIgnoreCase(ownerLogin)) {
          owned.add(item);
        }
      }
      if (!slice.hasNext()) {
        break;
      }
    }
    if (last != null && last.hasNext()) {
      throw new IncompleteObservationException();
    }
    return owned;
  }

  private ProbeResult probeTraffic(
      CollectionContext context, String origin, JobRequest job, List<RepositoryObservation> owned) {
    int trafficOk = 0;
    int checked = 0;
    int permissionDenied = 0;
    for (RepositoryObservation repo : owned) {
      if (checked >= 3) {
        break;
      }
      JobRequest probe = trafficProbe(job, repo);
      checked++;
      try {
        checkpoint.get(
            context,
            "access-check-views:" + repo.githubId(),
            TrafficSeries.class,
            () -> github.views(origin, probe));
        trafficOk++;
      } catch (RuntimeException ex) {
        CollectorProtocol.AccessCheckObservation rejected = classifyFailure(ex, checked, trafficOk);
        if (rejected != null) {
          return new ProbeResult(checked, trafficOk, permissionDenied, rejected);
        }
        if (isPermissionDenied(ex)) {
          permissionDenied++;
        } else if (!isRateLimited(ex)) {
          throw ex;
        }
      }
    }
    return new ProbeResult(checked, trafficOk, permissionDenied, null);
  }

  private static JobRequest trafficProbe(JobRequest job, RepositoryObservation repo) {
    return new JobRequest(
        job.schemaVersion(),
        job.requestId(),
        job.jobId(),
        job.attemptId(),
        TaskType.TRAFFIC,
        new CollectorProtocol.RepositoryTarget(repo.githubId(), repo.owner().login(), repo.name()),
        job.businessDate(),
        job.configurationRevision(),
        CollectorProtocol.Parameters.repository(),
        job.destinationRef(),
        job.deadlineAt(),
        job.authorization());
  }

  private static CollectorProtocol.AccessCheckObservation classifyFailure(
      RuntimeException ex, int checked, int trafficOk) {
    String message = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase();
    if (message.contains("401") || message.contains("bad credentials")) {
      return new CollectorProtocol.AccessCheckObservation(
          "TOKEN_REJECTED", "GitHub rejected the token.", checked, trafficOk, false);
    }
    return null;
  }

  private static boolean isPermissionDenied(RuntimeException ex) {
    String message = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase();
    return message.contains("403") || message.contains("permission");
  }

  private static boolean isRateLimited(RuntimeException ex) {
    String message = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase();
    return message.contains("rate limit");
  }

  private static CollectorProtocol.AccessCheckObservation classify(ProbeResult probe) {
    if (probe.trafficOk() == probe.checked()) {
      return new CollectorProtocol.AccessCheckObservation(
          "SUCCESS",
          "Last check successful. GitHub accepted the token. Access checks completed.",
          probe.checked(),
          probe.trafficOk(),
          true);
    }
    if (probe.permissionDenied() > 0) {
      return new CollectorProtocol.AccessCheckObservation(
          "PARTIAL",
          "Token authenticated, but Administration: Read appears incomplete for traffic.",
          probe.checked(),
          probe.trafficOk(),
          true);
    }
    return new CollectorProtocol.AccessCheckObservation(
        "PARTIAL",
        "Token authenticated, but traffic access is incomplete for some repositories.",
        probe.checked(),
        probe.trafficOk(),
        true);
  }

  private record ProbeResult(
      int checked,
      int trafficOk,
      int permissionDenied,
      CollectorProtocol.AccessCheckObservation rejected) {}
}

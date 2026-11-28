package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.catalog.service.DashboardResponse;
import com.kholodilin.repogrowth.catalog.service.DashboardResponse.ActiveCollection;
import com.kholodilin.repogrowth.catalog.service.DashboardResponse.JobStatus;
import com.kholodilin.repogrowth.catalog.service.DashboardResponse.RepositoryRow;
import com.kholodilin.repogrowth.collection.model.AdminCollectionTask;
import com.kholodilin.repogrowth.collection.repository.AdminCollectionProgressJdbcRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Admin operational projection only; Public APIs never use this payload. Returns a typed {@link
 * DashboardResponse}; JSON serialization happens at the controller/API boundary.
 */
@Component
public class AdminCollectionProgress {
  private final AdminCollectionProgressJdbcRepository progress;

  public AdminCollectionProgress(AdminCollectionProgressJdbcRepository progress) {
    this.progress = progress;
  }

  public DashboardResponse apply(DashboardResponse dashboard) {
    if (dashboard == null || dashboard.repositories().isEmpty()) return dashboard;
    var ids = dashboard.repositories().stream().map(RepositoryRow::id).toList();
    var tasks = progress.activeTasks(ids);
    if (tasks.isEmpty()) return dashboard;
    int successful = 0;
    for (AdminCollectionTask task : tasks) if ("SUCCEEDED".equals(task.state())) successful++;
    ActiveCollection active = new ActiveCollection("RUNNING", successful, tasks.size());
    List<RepositoryRow> repositories = new ArrayList<>(dashboard.repositories().size());
    for (RepositoryRow row : dashboard.repositories()) {
      var scoped =
          tasks.stream().filter(task -> task.repositoryId() == row.id()).toList();
      if (scoped.isEmpty()) {
        repositories.add(row);
        continue;
      }
      List<JobStatus> jobs = new ArrayList<>(scoped.size());
      for (AdminCollectionTask task : scoped) {
        String type = task.taskType(), state = task.state();
        jobs.add(
            new JobStatus(
                "STATS".equals(type) ? "REPOSITORY_STATS" : type,
                "SUCCEEDED".equals(state)
                    ? "SUCCESS"
                    : Set.of("READY", "ACCEPTED", "RETRY").contains(state) ? "PLANNED" : state,
                null));
      }
      repositories.add(
          new RepositoryRow(
              row.id(),
              row.fullName(),
              row.visitors(),
              row.views(),
              row.clones(),
              row.stars(),
              row.forks(),
              row.growthPercent(),
              "RUNNING",
              jobs,
              row.archived(),
              row.activityAt(),
              row.activityStatus(),
              row.discoverabilityPassed(),
              row.discoverabilityTotal(),
              row.accessible(),
              row.trafficPermissionMissing(),
              row.trafficNotice()));
    }
    return new DashboardResponse(
        dashboard.period(),
        dashboard.from(),
        dashboard.to(),
        dashboard.lastSyncAt(),
        dashboard.state(),
        dashboard.partialData(),
        dashboard.collectionWarning(),
        active,
        dashboard.summary(),
        dashboard.traffic(),
        List.copyOf(repositories),
        dashboard.highlights(),
        dashboard.stats());
  }
}

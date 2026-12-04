package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.model.AdminCollectionTask;
import com.kholodilin.repogrowth.collection.model.CollectionProgressOverlay;
import com.kholodilin.repogrowth.collection.model.CollectionProgressOverlay.ActiveSummary;
import com.kholodilin.repogrowth.collection.model.CollectionProgressOverlay.JobView;
import com.kholodilin.repogrowth.collection.repository.AdminCollectionProgressJdbcRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Admin operational projection only; Public APIs never use this payload. Returns a collection-owned
 * overlay; portfolio merges it into DashboardResponse.
 */
@Component
public class AdminCollectionProgress {
  private final AdminCollectionProgressJdbcRepository progress;

  public AdminCollectionProgress(AdminCollectionProgressJdbcRepository progress) {
    this.progress = progress;
  }

  public CollectionProgressOverlay forRepositories(List<Long> repositoryIds) {
    if (repositoryIds == null || repositoryIds.isEmpty()) {
      return new CollectionProgressOverlay(null, Map.of());
    }
    var tasks = progress.activeTasks(repositoryIds);
    if (tasks.isEmpty()) {
      return new CollectionProgressOverlay(null, Map.of());
    }
    int successful = 0;
    for (AdminCollectionTask task : tasks) {
      if ("SUCCEEDED".equals(task.state())) {
        successful++;
      }
    }
    ActiveSummary active = new ActiveSummary("RUNNING", successful, tasks.size());
    Map<Long, List<JobView>> jobsByRepository = new LinkedHashMap<>();
    for (AdminCollectionTask task : tasks) {
      String type = task.taskType();
      String state = task.state();
      jobsByRepository
          .computeIfAbsent(task.repositoryId(), id -> new ArrayList<>())
          .add(
              new JobView(
                  "STATS".equals(type) ? "REPOSITORY_STATS" : type,
                  "SUCCEEDED".equals(state)
                      ? "SUCCESS"
                      : Set.of("READY", "ACCEPTED", "RETRY").contains(state) ? "PLANNED" : state,
                  null));
    }
    return new CollectionProgressOverlay(active, Map.copyOf(jobsByRepository));
  }
}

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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse;
import com.kholodilin.repogrowth.collection.util.AdminCollectionJobMapping;

/**
 * Admin operational projection only; Public APIs never use this payload. Returns a collection-owned
 * overlay; portfolio merges it into DashboardResponse.
 */
@RequiredArgsConstructor
@Service
public class AdminCollectionProgress {
  private final AdminCollectionProgressJdbcRepository progress;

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
      if (AdminCollectionJobMapping.succeeded(task.state())) {
        successful++;
      }
    }
    ActiveSummary active = new ActiveSummary("RUNNING", successful, tasks.size());
    Map<Long, List<JobView>> jobsByRepository = new LinkedHashMap<>();
    for (AdminCollectionTask task : tasks) {
      jobsByRepository
          .computeIfAbsent(task.repositoryId(), id -> new ArrayList<>())
          .add(
              new JobView(
                  AdminCollectionJobMapping.jobType(task.taskType()),
                  AdminCollectionJobMapping.status(task.state()),
                  null));
    }
    return new CollectionProgressOverlay(active, Map.copyOf(jobsByRepository));
  }
}

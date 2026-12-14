package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.github.AssignedGithubSource;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.IncompleteObservationException;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.model.github.RepositoryPage;
import com.kholodilin.collector.service.ObservationCheckpoint;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** {@code DISCOVER_REPOSITORIES} collector. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class DiscoveryTaskCollector {
  private final ObservationCheckpoint checkpoint;
  private final AssignedGithubSource github;

  public void collect(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    List<RepositoryObservation> all = new ArrayList<>();
    RepositoryPage last = null;
    for (int page = 1; page <= github.maximumPages(); page++) {
      int current = page;
      RepositoryPage slice =
          checkpoint.get(
              context,
              "accessible-repositories:" + current,
              RepositoryPage.class,
              () -> github.accessibleRepositoriesPage(origin, job, current));
      last = slice;
      all.addAll(slice.items());
      if (!slice.hasNext()) {
        break;
      }
    }
    if (last != null && last.hasNext()) {
      throw new IncompleteObservationException();
    }
    draft.discovered =
        job.repository() == null
            ? List.copyOf(all)
            : all.stream()
                .filter(item ->
                    item.owner() != null
                        && item.owner().login().equalsIgnoreCase(job.repository().owner()))
                .toList();
  }
}

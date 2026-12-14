package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.SourceObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.integration.github.AssignedGithubSource;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.github.PopularSources;
import com.kholodilin.collector.service.ObservationCheckpoint;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** {@code REFERRERS} / {@code POPULAR_PATHS} collector. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class PopularSourcesTaskCollector {
  private final ObservationCheckpoint checkpoint;
  private final AssignedGithubSource github;

  public void collect(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    PopularSources popular =
        checkpoint.get(
            context,
            "sources",
            PopularSources.class,
            () ->
                job.type() == TaskType.POPULAR_PATHS
                    ? github.popularPaths(origin, job)
                    : github.referrers(origin, job));
    for (var entry : popular.entries()) {
      draft.sources.add(
          new SourceObservation(entry.key(), entry.title(), entry.count(), entry.uniques()));
    }
  }
}

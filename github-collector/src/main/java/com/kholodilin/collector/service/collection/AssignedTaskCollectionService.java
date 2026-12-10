package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.ExecutionSettings;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Orchestrates assigned GitHub collection: routes each task type through {@link
 * TaskTypeDispatcher}, fills a {@link CollectionDraft}, then projects a contract {@link Snapshot}.
 *
 * <p>Does not own task-type handlers; those live in dedicated collectors so the dispatcher never
 * calls back into this service.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class AssignedTaskCollectionService {
  private final CollectionSnapshotAssembler snapshots;
  private final TaskTypeDispatcher dispatcher;
  private final ExecutionSettings settings;

  /**
   * Collects one assigned job into a typed {@link Snapshot}. Downstream handlers own task-specific
   * INFO/ERROR detail; this method logs the dispatch boundary only.
   */
  public Snapshot collect(CollectionContext context, JobRequest job) {
    String origin = context.trustedOrigin();
    String repositoryId = job.repository() == null ? null : job.repository().githubId();
    log.info("Assigned collect start type={} repository={}", job.type(), repositoryId);
    try {
      CollectionDraft draft = new CollectionDraft();
      draft.sourceWindowPages = settings.maximumPages();
      dispatcher.dispatch(context, origin, job, draft);
      Snapshot snapshot = snapshots.toSnapshot(context, draft);
      log.info("Assigned collect complete type={} repository={}", job.type(), repositoryId);
      return snapshot;
    } catch (RuntimeException failure) {
      log.error(
          "Assigned collect failed type={} repository={} origin={}",
          job.type(),
          repositoryId,
          origin,
          failure);
      throw failure;
    }
  }
}

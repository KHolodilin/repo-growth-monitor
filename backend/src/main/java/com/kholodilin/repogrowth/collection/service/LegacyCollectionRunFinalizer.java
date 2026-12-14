package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.model.LegacyTaskFailureContext;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.model.OrphanLegacyRunRow;
import com.kholodilin.repogrowth.collection.repository.CollectorHistoryStore;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps legacy {@code collection_run}/{@code collection_job} progress in sync when orchestration
 * ends without a collector result (ATTEMPT_LIMIT, docker recreate orphans). Without this the UI
 * banner can freeze on RUNNING forever.
 */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class LegacyCollectionRunFinalizer {
  static final List<String> LEGACY_JOB_TYPES =
      List.of(
          "REPOSITORY_STATS",
          "TRAFFIC",
          "REFERRERS",
          "POPULAR_PATHS",
          "GROWTH_EVENTS",
          "LANGUAGES");

  private final CollectorHistoryStore history;
  private final TransactionTemplate tx;

  /** Map orchestration task failure onto the matching legacy collection_job row when applicable. */
  public void recordTaskFailure(Object taskId, String errorCode, String message) {
    tx.executeWithoutResult(status -> writeTaskFailure(taskId, errorCode, message));
  }

  /**
   * Finalize RUNNING legacy runs that have no open tasks left (typical after collector recreate +
   * recovery exhaustion without result delivery).
   */
  public int finalizeOrphanRuns() {
    Integer closed = tx.execute(status -> closeOrphans());
    return closed == null ? 0 : closed;
  }

  @Scheduled(fixedDelayString = "${rgm.orchestration.legacy-run-reconcile-interval:5000}")
  public void tick() {
    finalizeOrphanRuns();
  }

  private void writeTaskFailure(Object taskId, String errorCode, String message) {
    if (!(taskId instanceof Number number)) return;
    var context = history.legacyTaskContext(number.longValue());
    if (context.isEmpty()) return;
    LegacyTaskFailureContext row = context.get();
    if (row.repositoryId() == null || row.businessDate() == null) return;
    String legacyType = legacyJobType(row.taskType());
    if (legacyType == null) return;
    long repositoryId = row.repositoryId();
    long run = history.ensureLegacyRun(repositoryId, row.businessDate());
    history.upsertLegacyJob(
        run,
        repositoryId,
        legacyType,
        row.businessDate(),
        "FAILED",
        errorCode,
        message == null ? errorCode : message);
    history.refreshLegacyRun(run);
  }

  private int closeOrphans() {
    int closed = 0;
    for (OrphanLegacyRunRow run : history.orphanRunningRuns(15_000)) {
      long runId = run.id();
      long repositoryId = run.repositoryId();
      for (String jobType : LEGACY_JOB_TYPES) {
        history.insertFailedLegacyJobIfAbsent(
            runId,
            repositoryId,
            jobType,
            run.businessDate(),
            OrchestrationStates.REASON_ATTEMPT_LIMIT,
            "No collector result before orchestration ended");
      }
      history.refreshLegacyRun(runId);
      closed++;
    }
    return closed;
  }

  static String legacyJobType(String taskType) {
    if (taskType == null) return null;
    return switch (taskType) {
      case "STATS" -> "REPOSITORY_STATS";
      case "TRAFFIC", "REFERRERS", "POPULAR_PATHS", "GROWTH_EVENTS", "LANGUAGES" -> taskType;
      default -> null;
    };
  }
}

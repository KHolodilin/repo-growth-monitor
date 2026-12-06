package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.repository.CollectorHistoryJdbcRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps legacy {@code collection_run}/{@code collection_job} progress in sync when orchestration
 * ends without a collector result (ATTEMPT_LIMIT, docker recreate orphans). Without this the UI
 * banner can freeze on RUNNING forever.
 */
@Service
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class LegacyCollectionRunFinalizer {
  static final List<String> LEGACY_JOB_TYPES =
      List.of("REPOSITORY_STATS", "TRAFFIC", "REFERRERS", "POPULAR_PATHS", "GROWTH_EVENTS");

  private final CollectorHistoryJdbcRepository history;
  private final TransactionTemplate tx;

  public LegacyCollectionRunFinalizer(
      CollectorHistoryJdbcRepository history, PlatformTransactionManager tm) {
    this.history = history;
    this.tx = new TransactionTemplate(tm);
  }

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
    Map<String, Object> row = context.get();
    if (row.get("repository_id") == null || row.get("business_date") == null) return;
    String legacyType = legacyJobType((String) row.get("task_type"));
    if (legacyType == null) return;
    long repositoryId = ((Number) row.get("repository_id")).longValue();
    LocalDate businessDate = (LocalDate) row.get("business_date");
    long run = history.ensureLegacyRun(repositoryId, businessDate);
    history.upsertLegacyJob(
        run,
        repositoryId,
        legacyType,
        businessDate,
        "FAILED",
        errorCode,
        message == null ? errorCode : message);
    history.refreshLegacyRun(run);
  }

  private int closeOrphans() {
    int closed = 0;
    for (Map<String, Object> run : history.orphanRunningRuns(15_000)) {
      long runId = ((Number) run.get("id")).longValue();
      long repositoryId = ((Number) run.get("repository_id")).longValue();
      LocalDate businessDate = (LocalDate) run.get("business_date");
      for (String jobType : LEGACY_JOB_TYPES) {
        history.insertFailedLegacyJobIfAbsent(
            runId,
            repositoryId,
            jobType,
            businessDate,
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
      case "TRAFFIC", "REFERRERS", "POPULAR_PATHS", "GROWTH_EVENTS" -> taskType;
      default -> null;
    };
  }
}

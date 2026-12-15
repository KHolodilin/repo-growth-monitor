package com.kholodilin.collector.service;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.ErrorCode;
import com.kholodilin.collector.contracts.CollectorProtocol.Failure;
import com.kholodilin.collector.contracts.CollectorProtocol.JobStatus;
import com.kholodilin.collector.model.LocalJobState;
import com.kholodilin.collector.repository.JobQueue;
import com.kholodilin.collector.util.JobStateMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Status, diagnostics and result recovery for an authenticated origin. Everything is scoped to the
 * caller's origin; unknown and foreign jobs are indistinguishable.
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
public final class RecoveryService {
  private final JobQueue queue;
  private final ObjectProvider<JobExecutionService> execution;
  private final CollectorLifecycleGate gate;

  /** Whether this node executes assignments (the executor bean exists). */
  public boolean executionEnabled() {
    return execution.getIfAvailable() != null;
  }

  /**
   * Whether this node is currently willing to take work. Requires an executor and an open lifecycle
   * gate — a closed gate reports not accepting even when the executor bean still exists.
   */
  public boolean accepting() {
    return executionEnabled() && gate.accepting();
  }

  public Map<String, Object> nodeStatus(String origin) {
    Map<String, Object> values = new LinkedHashMap<>(queue.diagnostics(origin));
    values.put("schemaVersion", CollectorProtocol.VERSION);
    values.put("executionEnabled", executionEnabled());
    values.put("accepting", accepting());
    values.put("capabilities", List.of("in-memory-jobs", "status", "result-recovery"));
    return values;
  }

  public Optional<JobStatus> statusByAttempt(UUID attemptId, String origin) {
    return queue.statusByAttempt(attemptId, origin).map(RecoveryService::wire);
  }

  public Optional<JobStatus> status(UUID publicId, String origin) {
    return queue.status(publicId, origin).map(RecoveryService::wire);
  }

  /** The stored terminal result envelope exactly as it will be delivered. */
  public Optional<String> result(UUID publicId, String origin) {
    return queue.result(publicId, origin);
  }

  public boolean confirmDelivery(UUID publicId, String origin, UUID eventId) {
    return queue.confirmDelivery(publicId, origin, eventId);
  }

  public boolean requeueDelivery(UUID publicId, String origin) {
    return queue.requeueDelivery(publicId, origin);
  }

  private static JobStatus wire(JobQueue.Status view) {
    Failure wait =
        view.state() == LocalJobState.RETRY && view.nextAttemptAt() != null
            ? new Failure(
                ErrorCode.SOURCE_UNAVAILABLE,
                true,
                "Waiting before next attempt",
                view.nextAttemptAt())
            : null;
    return new JobStatus(
        CollectorProtocol.VERSION,
        view.publicId(),
        view.jobId(),
        view.attemptId(),
        JobStateMapper.toWire(view.state()),
        view.updatedAt(),
        view.resultId(),
        wait);
  }
}

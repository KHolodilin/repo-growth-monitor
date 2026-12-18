package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.idempotency.*;
import com.kholodilin.idempotency.jackson.CanonicalJsonFingerprintStrategy;
import com.kholodilin.repogrowth.collection.model.CollectorResultReceiptRow;
import com.kholodilin.repogrowth.collection.model.IngestionCollectionTaskRow;
import com.kholodilin.repogrowth.collection.model.LockedAttemptDispatch;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.repository.CollectorResultIngestionJdbcRepository;
import com.kholodilin.repogrowth.collection.util.CollectorResultIdentity;
import com.kholodilin.repogrowth.collection.util.CollectorResultValidator;
import com.kholodilin.repogrowth.common.api.*;
import com.kholodilin.repogrowth.common.util.ScopedIdempotency;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@RequiredArgsConstructor
@Slf4j
@Service
@ConditionalOnProperty(
    name = {"rgm.orchestration.enabled", "rgm.credentials.enabled"},
    havingValue = "true")
public class CollectorResultIngestion {
  public record Applied(UUID eventId, String outcome) {}

  private final CollectorResultIngestionJdbcRepository ingestion;
  private final TransactionTemplate tx;

  @Qualifier("rgmIdempotency")
  private final IdempotencyService idempotency;

  private final CollectorHistoryApplier history;
  private final JsonMapper json;
  private final Clock clock;

  public Applied apply(String node, ResultDelivery result) {
    if (json.writeValueAsString(result).getBytes(StandardCharsets.UTF_8).length > 5 * 1024 * 1024)
      throw ApiException.validation("Collector result exceeds 5MB");
    log.info(
        "Collector result apply start node={} jobId={} attemptId={} type={}",
        node,
        result.jobId(),
        result.attemptId(),
        result.type());
    try {
      Applied applied = tx.execute(status -> applyLocked(node, result));
      log.info(
          "Collector result apply done node={} jobId={} attemptId={} outcome={}",
          node,
          result.jobId(),
          result.attemptId(),
          applied == null ? null : applied.outcome());
      return applied;
    } catch (RuntimeException ex) {
      log.error(
          "Collector result apply failed node={} jobId={} attemptId={}",
          node,
          result.jobId(),
          result.attemptId(),
          ex);
      throw ex;
    }
  }

  private Applied applyLocked(String node, ResultDelivery result) {
    var requests = ingestion.lockRequestByJob(result.jobId());
    if (requests.isEmpty()) throw ApiException.notFound("Assigned task not found");
    var tasks = ingestion.lockTask(result.jobId());
    var task = tasks.getFirst();
    var attempts = ingestion.lockAttempt(result.attemptId(), task.id());
    if (attempts.isEmpty() || !node.equals(attempts.getFirst().nodeKey())) {
      throw ApiException.forbidden("Result is not authorized for this assignment");
    }
    LockedAttemptDispatch attempt = attempts.getFirst();
    JobRequest job = json.readValue(attempt.payloadJson(), JobRequest.class);
    CollectorResultIdentity.requireMatching(job, result, attempt);
    CollectorResultValidator.validate(result, job);
    String scoped = ScopedIdempotency.key("node:" + node, result.eventId().toString());
    return idempotency
        .operation("APPLY_COLLECTOR_RESULT")
        .key(scoped)
        .request(result)
        .execute(
            Applied.class, () -> ExecutionResult.success(applyOnce(task, attempt, job, result)))
        .valueOrThrow();
  }

  private Applied applyOnce(
      IngestionCollectionTaskRow task,
      LockedAttemptDispatch attempt,
      JobRequest job,
      ResultDelivery result) {
    String hash = new CanonicalJsonFingerprintStrategy().calculate(result);
    var receipts = ingestion.lockReceipts(result.attemptId(), result.eventId(), result.resultId());
    if (!receipts.isEmpty()) {
      return replay(receipts.getFirst(), result, hash);
    }
    boolean pastDeadline = job.deadlineAt() != null && !job.deadlineAt().isAfter(clock.instant());
    boolean current =
        !pastDeadline
            && result.attemptId().equals(task.currentAttemptId())
            && OrchestrationStates.OPEN_TASK.contains(task.state());
    String outcome = current ? "APPLIED" : "IGNORED";
    if (current) {
      history.apply(task, job, result);
      String state = result.status().name();
      ingestion.completeTask(state, task.id(), result.attemptId());
      ingestion.completeAttempt(state, result.collectorJobId(), result.attemptId());
    }
    ingestion.insertReceipt(
        result.eventId(),
        result.resultId(),
        result.attemptId(),
        task.id(),
        attempt.nodeId(),
        hash,
        outcome);
    ingestion.completeRequestIfIdle(task.requestId());
    return new Applied(result.eventId(), outcome);
  }

  private Applied replay(CollectorResultReceiptRow old, ResultDelivery result, String hash) {
    if (!hash.equals(old.payloadHash())
        || !result.eventId().equals(old.eventId())
        || !result.attemptId().equals(old.attemptId()))
      throw CollectorResultIdentity.conflict(result);
    return new Applied(result.eventId(), old.outcome());
  }
}

package com.kholodilin.repogrowth.collection.repository;

import com.kholodilin.repogrowth.collection.model.DispatchClaim;
import com.kholodilin.repogrowth.collection.model.DispatchError;
import com.kholodilin.repogrowth.collection.model.DispatchSendResult;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.common.util.SqlTime;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@RequiredArgsConstructor
@Repository
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class DispatchRepository {
  private static final String CLAIM_JOINS =
      """
      FROM collector_dispatch d
      JOIN collection_attempt a ON a.public_id=d.attempt_id
      JOIN collection_task t ON t.id=a.task_id
      JOIN collection_request r ON r.id=t.request_id
      WHERE a.state<>'CANCELLED'
        AND t.state<>'CANCELLED'
        AND r.state<>'CANCELLED'
      """;
  private static final String DUE_CLAIM =
      "SELECT d.id "
          + CLAIM_JOINS
          + """
            AND d.state IN ('READY','RETRY') AND d.next_attempt_at<=clock_timestamp()
          ORDER BY d.next_attempt_at,d.id LIMIT 1 FOR UPDATE OF d SKIP LOCKED
          """;
  private static final String EXPIRED_SEND_CLAIM =
      "SELECT d.id "
          + CLAIM_JOINS
          + """
            AND d.state='SENDING' AND d.locked_until<=clock_timestamp()
          ORDER BY d.next_attempt_at,d.id LIMIT 1 FOR UPDATE OF d SKIP LOCKED
          """;

  /**
   * One claim in this many looks at an expired {@code SENDING} row first. A continuous READY queue
   * must not hide a lost sender until the job deadline.
   */
  static final int EXPIRED_SEND_EVERY = 8;

  private final JdbcTemplate jdbc;
  private final TransactionTemplate tx;
  private final JsonMapper json;
  private final AtomicInteger claimTicks = new AtomicInteger();

  public Optional<DispatchClaim> claim(String owner, Duration lease) {
    if (owner == null || owner.isBlank() || owner.length() > 128)
      throw new IllegalArgumentException("Invalid dispatch owner");
    Objects.requireNonNull(lease, "lease");
    if (lease.isZero() || lease.isNegative())
      throw new IllegalArgumentException("Dispatch lease must be positive");
    return tx.execute(status -> {
      boolean recoverSend = claimTicks.incrementAndGet() % EXPIRED_SEND_EVERY == 0;
      var ids = jdbc.queryForList(recoverSend ? EXPIRED_SEND_CLAIM : DUE_CLAIM, Long.class);
      if (ids.isEmpty()) {
        ids = jdbc.queryForList(recoverSend ? DUE_CLAIM : EXPIRED_SEND_CLAIM, Long.class);
      }
      if (ids.isEmpty()) return Optional.empty();
      long id = ids.getFirst();
      jdbc.update(
          "UPDATE collector_dispatch SET state='SENDING',send_count=send_count+1,generation=generation+1,locked_by=?,locked_until=clock_timestamp()+(? * interval '1 millisecond') WHERE id=?",
          owner,
          lease.toMillis(),
          id);
      return Optional.of(
          jdbc.queryForObject(
              "SELECT d.*,n.node_key FROM collector_dispatch d JOIN collection_attempt a ON a.public_id=d.attempt_id JOIN collector_node n ON n.id=a.node_id WHERE d.id=?",
              (r, n) -> {
                String payload = r.getString("payload");
                JsonNode tree = json.readTree(payload);
                return new DispatchClaim(
                    id,
                    owner,
                    r.getLong("generation"),
                    r.getString("node_key"),
                    r.getString("endpoint"),
                    payload,
                    UUID.fromString(tree.path("requestId").asText()),
                    UUID.fromString(tree.path("jobId").asText()),
                    UUID.fromString(tree.path("attemptId").asText()),
                    Instant.parse(tree.path("deadlineAt").asText()),
                    r.getInt("send_count"));
              },
              id));
    });
  }

  private boolean lock(DispatchClaim claim) {
    // Result application serializes request aggregate completion before locking its task.
    jdbc.queryForList(
        "SELECT r.id FROM collection_request r JOIN collection_task t ON t.request_id=r.id WHERE t.public_id=? FOR UPDATE OF r",
        Long.class,
        claim.jobId());
    // Recovery and result application take the task lock first; keep the same lock order.
    jdbc.queryForList(
        "SELECT id FROM collection_task WHERE public_id=? FOR UPDATE", Long.class, claim.jobId());
    return !jdbc.queryForList(
            "SELECT id FROM collector_dispatch WHERE id=? AND state='SENDING' AND generation=? AND locked_by=? AND locked_until>clock_timestamp() FOR UPDATE",
            Long.class,
            claim.id(),
            claim.generation(),
            claim.owner())
        .isEmpty();
  }

  public boolean acknowledge(DispatchClaim claim, DispatchSendResult.Accepted accepted) {
    if (!accepted.jobId().equals(claim.jobId()) || !accepted.attemptId().equals(claim.attemptId()))
      throw new IllegalArgumentException("Collector acceptance identity mismatch");
    return Boolean.TRUE.equals(
        tx.execute(status -> {
          if (!lock(claim)) return false;
          var known =
              jdbc.queryForList(
                  "SELECT collector_job_id FROM collection_attempt WHERE public_id=? AND collector_job_id IS NOT NULL",
                  UUID.class,
                  accepted.attemptId());
          if (!known.isEmpty() && !known.getFirst().equals(accepted.collectorJobId()))
            throw new IllegalArgumentException("Collector acceptance local identity changed");
          // Terminal callback can commit before this response: never downgrade its state.
          jdbc.update(
              "UPDATE collection_attempt SET state=CASE WHEN state='ASSIGNED' THEN 'ACCEPTED' ELSE state END,collector_job_id=coalesce(collector_job_id,?),accepted_at=coalesce(accepted_at,?) WHERE public_id=?",
              accepted.collectorJobId(),
              SqlTime.ts(accepted.acceptedAt()),
              accepted.attemptId());
          jdbc.update(
              "UPDATE collection_task SET state='ACCEPTED' WHERE public_id=? AND current_attempt_id=? AND state='READY'",
              accepted.jobId(),
              accepted.attemptId());
          jdbc.update(
              "UPDATE collector_dispatch SET state='ACKED',locked_by=NULL,locked_until=NULL,acknowledged_at=clock_timestamp(),last_error=NULL WHERE id=?",
              claim.id());
          return true;
        }));
  }

  /**
   * Persist a failed dispatch outcome with an already-computed next-attempt delay. Retry backoff is
   * owned by the calling service.
   */
  public boolean failed(
      DispatchClaim claim, DispatchError error, boolean retryable, Duration delay) {
    return failed(claim, error, retryable, delay, false);
  }

  /**
   * @param preserveSendBudget when true (capacity HTTP_RETRY with Retry-After), undo the claim-time
   *     {@code send_count} bump so soft capacity does not burn execution-attempt accounting
   */
  public boolean failed(
      DispatchClaim claim,
      DispatchError error,
      boolean retryable,
      Duration delay,
      boolean preserveSendBudget) {
    Objects.requireNonNull(error, "error");
    Objects.requireNonNull(delay, "delay");
    if (delay.isNegative()) throw new IllegalArgumentException("Retry delay must not be negative");
    String sendAdjust = preserveSendBudget ? ",send_count=GREATEST(send_count-1,0)" : "";
    return jdbc.update(
            "UPDATE collector_dispatch SET state=?,last_error=?,next_attempt_at=clock_timestamp()+(? * interval '1 millisecond'),locked_by=NULL,locked_until=NULL"
                + sendAdjust
                + " WHERE id=? AND state='SENDING' AND generation=? AND locked_by=? AND locked_until>clock_timestamp()",
            retryable ? "RETRY" : "BLOCKED",
            error.name(),
            delay.toMillis(),
            claim.id(),
            claim.generation(),
            claim.owner())
        == 1;
  }

  public boolean expired(DispatchClaim claim) {
    return Boolean.TRUE.equals(
        tx.execute(status -> {
          if (!lock(claim)) return false;
          // Pending ASSIGNED/ACCEPTED only: ACKED+RUNNING is no longer claimable here. Stagnation
          // and deadline for RUNNING are recovered by CollectorAttemptReconciler (F03) using status
          // progress timestamps — extending this UPDATE to RUNNING would race ACK/result apply.
          jdbc.update(
              "UPDATE collection_attempt SET state='FAILED',completed_at=clock_timestamp() WHERE public_id=? AND state IN ('ASSIGNED','ACCEPTED')",
              claim.attemptId());
          jdbc.update(
              "UPDATE collection_task SET state='FAILED',completed_at=clock_timestamp() WHERE public_id=? AND current_attempt_id=? AND state IN ('READY','ACCEPTED')",
              claim.jobId(),
              claim.attemptId());
          jdbc.update(
              "UPDATE collector_dispatch SET state='EXPIRED',locked_by=NULL,locked_until=NULL,last_error=? WHERE id=?",
              OrchestrationStates.LAST_ERROR_DEADLINE,
              claim.id());
          jdbc.update(
              """
              UPDATE collection_request r SET state=
              """
                  + CollectionRequestCloseSql.IDLE_STATE
                  + """
                  ,completed_at=clock_timestamp()
                  WHERE r.public_id=? AND r.state='ACTIVE' AND NOT EXISTS(SELECT 1 FROM collection_task t WHERE t.request_id=r.id AND t.state IN ('READY','ACCEPTED','RUNNING','RETRY'))
                  """,
              claim.requestId());
          return true;
        }));
  }
}

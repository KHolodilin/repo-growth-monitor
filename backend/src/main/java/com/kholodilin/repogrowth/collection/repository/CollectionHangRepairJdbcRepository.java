package com.kholodilin.repogrowth.collection.repository;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Locates and closes expired ACTIVE collection requests for hang repair. */
@RequiredArgsConstructor
@Repository
@ConditionalOnProperty(
    name = {"rgm.orchestration.enabled", "rgm.credentials.enabled"},
    havingValue = "true")
public class CollectionHangRepairJdbcRepository {
  private final JdbcTemplate jdbc;

  /**
   * Overdue only when the current attempt's {@code collector_dispatch.deadline_at} has passed.
   * {@code collection_attempt} has no deadline column. A missing dispatch row is not treated as
   * overdue (TZ §8.2 / IT12).
   */
  private static final String HANG_PREDICATE =
      """
      r.state='ACTIVE'
        AND EXISTS (
          SELECT 1 FROM collection_task t
          JOIN collection_attempt a ON a.public_id=t.current_attempt_id
          JOIN collector_dispatch d ON d.attempt_id=a.public_id
          WHERE t.request_id=r.id
            AND t.state IN ('READY','ACCEPTED','RUNNING','RETRY')
            AND d.deadline_at <= clock_timestamp()
        )
        AND NOT EXISTS (
          SELECT 1 FROM collection_task t
          JOIN collection_attempt a ON a.public_id=t.current_attempt_id
          JOIN collector_dispatch d ON d.attempt_id=a.public_id
          WHERE t.request_id=r.id
            AND t.state IN ('READY','ACCEPTED','RUNNING','RETRY')
            AND a.state IN ('ASSIGNED','ACCEPTED','RUNNING')
            AND d.deadline_at > clock_timestamp()
        )
      """;

  private static final String SELECT_CANDIDATES =
      """
      SELECT r.id AS "requestId", r.public_id AS "requestPublicId", r.repository_id AS "repositoryId",
             r.state, r.created_at AS "createdAt"
      FROM collection_request r
      WHERE
      """
          + HANG_PREDICATE;

  public List<Map<String, Object>> findExpiredActive(
      List<UUID> requestPublicIds, Duration stalledAfter, int limit) {
    int capped = Math.max(1, Math.min(limit <= 0 ? 100 : limit, 500));
    requireStalled(stalledAfter);
    if (requestPublicIds != null && !requestPublicIds.isEmpty()) {
      List<Map<String, Object>> rows = new ArrayList<>();
      for (UUID publicId : requestPublicIds) {
        rows.addAll(jdbc.queryForList(SELECT_CANDIDATES + " AND r.public_id=?", publicId));
      }
      return rows.stream().limit(capped).toList();
    }
    return jdbc.queryForList(SELECT_CANDIDATES + " ORDER BY r.id LIMIT ?", capped);
  }

  public int cancelExpiredActive(long requestId, Duration stalledAfter) {
    requireStalled(stalledAfter);
    Long still =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM collection_request r WHERE r.id=? AND " + HANG_PREDICATE,
            Long.class,
            requestId);
    if (still == null || still == 0L) {
      return 0;
    }
    jdbc.update(
        """
        UPDATE collection_attempt a
        SET state='CANCELLED', completed_at=clock_timestamp()
        FROM collection_task t
        JOIN collector_dispatch d ON d.attempt_id=t.current_attempt_id
        WHERE a.public_id=t.current_attempt_id
          AND a.task_id=t.id
          AND t.request_id=?
          AND a.state IN ('ASSIGNED','ACCEPTED','RUNNING')
          AND d.deadline_at<=clock_timestamp()
        """,
        requestId);
    jdbc.update(
        """
        UPDATE collector_dispatch d
        SET state='BLOCKED', last_error='HANG_REPAIR', locked_by=NULL, locked_until=NULL
        FROM collection_attempt a
        JOIN collection_task t ON t.current_attempt_id=a.public_id
        WHERE d.attempt_id=a.public_id
          AND t.request_id=?
          AND d.state IN ('READY','RETRY','SENDING','ACKED')
          AND d.deadline_at<=clock_timestamp()
        """,
        requestId);
    jdbc.update(
        """
        UPDATE collection_task t
        SET state='CANCELLED', completed_at=clock_timestamp()
        FROM collection_attempt a
        JOIN collector_dispatch d ON d.attempt_id=a.public_id
        WHERE t.current_attempt_id=a.public_id
          AND t.request_id=?
          AND t.state IN ('READY','ACCEPTED','RUNNING','RETRY')
          AND d.deadline_at<=clock_timestamp()
        """,
        requestId);
    return jdbc.update(
        """
        UPDATE collection_request
        SET state='CANCELLED', completed_at=clock_timestamp()
        WHERE id=? AND state='ACTIVE'
        """,
        requestId);
  }

  private static void requireStalled(Duration stalledAfter) {
    if (stalledAfter != null && stalledAfter.isNegative()) {
      throw new IllegalArgumentException("stalledAfter must not be negative");
    }
  }
}

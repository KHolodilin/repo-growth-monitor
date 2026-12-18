package com.kholodilin.repogrowth.collection.repository;

import com.kholodilin.repogrowth.collection.model.AdminCollectionTask;
import com.kholodilin.repogrowth.collection.model.LatestRequestOutcome;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Persistence for admin-only active collection progress projections. */
@RequiredArgsConstructor
@Repository
public class AdminCollectionProgressJdbcRepository {

  private final NamedParameterJdbcTemplate jdbc;

  public List<AdminCollectionTask> activeTasks(List<Long> repositoryIds) {
    // Latest task per (task_type, target_key) so replaced FAILED/CANCELLED rows do not double-count
    // (TZ §8.3 / IT39).
    return jdbc.query(
        """
        SELECT DISTINCT ON (r.repository_id, t.task_type, t.target_key)
          r.repository_id, t.task_type, t.state, d.last_error
        FROM collection_request r
        JOIN collection_task t ON t.request_id = r.id
        LEFT JOIN collector_dispatch d ON d.attempt_id = t.current_attempt_id
        WHERE r.state = 'ACTIVE' AND r.repository_id IN (:ids)
        ORDER BY r.repository_id, t.task_type, t.target_key, t.id DESC
        """,
        Map.of("ids", repositoryIds),
        (rs, rowNum) ->
            new AdminCollectionTask(
                rs.getLong("repository_id"),
                rs.getString("task_type"),
                rs.getString("state"),
                rs.getString("last_error")));
  }

  /** Newest finished request per repository, including a dispatch reason when one was stored. */
  public List<LatestRequestOutcome> latestFinishedRequests(List<Long> repositoryIds) {
    if (repositoryIds.isEmpty()) {
      return List.of();
    }
    return jdbc.query(
        """
        SELECT DISTINCT ON (r.repository_id)
          r.repository_id, r.business_date, r.state,
          (
            SELECT d.last_error
            FROM collection_task t
            LEFT JOIN collector_dispatch d ON d.attempt_id = t.current_attempt_id
            WHERE t.request_id = r.id AND d.last_error IS NOT NULL
            ORDER BY t.id DESC
            LIMIT 1
          ) AS reason
        FROM collection_request r
        WHERE r.repository_id IN (:ids) AND r.state <> 'ACTIVE'
        ORDER BY r.repository_id, r.business_date DESC, r.id DESC
        """,
        Map.of("ids", repositoryIds),
        (rs, rowNum) ->
            new LatestRequestOutcome(
                rs.getLong("repository_id"),
                rs.getDate("business_date").toLocalDate(),
                rs.getString("state"),
                rs.getString("reason")));
  }
}

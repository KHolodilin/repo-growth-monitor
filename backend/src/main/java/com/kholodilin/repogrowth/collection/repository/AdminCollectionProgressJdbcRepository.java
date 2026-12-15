package com.kholodilin.repogrowth.collection.repository;

import com.kholodilin.repogrowth.collection.model.AdminCollectionTask;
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
          r.repository_id, t.task_type, t.state
        FROM collection_request r
        JOIN collection_task t ON t.request_id = r.id
        WHERE r.state = 'ACTIVE' AND r.repository_id IN (:ids)
        ORDER BY r.repository_id, t.task_type, t.target_key, t.id DESC
        """,
        Map.of("ids", repositoryIds),
        (rs, rowNum) ->
            new AdminCollectionTask(
                rs.getLong("repository_id"), rs.getString("task_type"), rs.getString("state")));
  }
}

package com.kholodilin.repogrowth.collection.repository;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Persistence for collection-request status projections. */
@Repository
public class CollectionRequestStatusJdbcRepository {

  private final JdbcTemplate jdbc;
  private final NamedParameterJdbcTemplate namedJdbc;

  public CollectionRequestStatusJdbcRepository(
      JdbcTemplate jdbc, NamedParameterJdbcTemplate namedJdbc) {
    this.jdbc = jdbc;
    this.namedJdbc = namedJdbc;
  }

  public List<Map<String, Object>> findRequest(
      UUID id, long callerId, Set<Long> administeredOwners) {
    return namedJdbc.queryForList(
        """
        SELECT request.public_id::text AS "requestId", request.state,
               request.created_at AS "createdAt", request.completed_at AS "completedAt"
        FROM collection_request request
        LEFT JOIN repository repo ON repo.id = request.repository_id
        LEFT JOIN github_credential credential
          ON request.repository_id IS NULL AND credential.ref = request.credential_ref
        WHERE request.public_id = :id
          AND (COALESCE(repo.owner_id, credential.owner_id) IN (:owners)
               OR credential.user_id = :callerId)
        """,
        Map.of(
            "id", id,
            "callerId", callerId,
            "owners",
                administeredOwners.isEmpty()
                    ? Collections.singletonList(null)
                    : administeredOwners));
  }

  public List<Map<String, Object>> findTasks(UUID requestPublicId) {
    return jdbc.queryForList(
        "SELECT t.public_id::text AS \"jobId\",t.task_type AS type,t.state,t.current_attempt_id::text AS \"attemptId\" FROM collection_task t JOIN collection_request r ON r.id=t.request_id WHERE r.public_id=? ORDER BY t.id",
        requestPublicId);
  }
}

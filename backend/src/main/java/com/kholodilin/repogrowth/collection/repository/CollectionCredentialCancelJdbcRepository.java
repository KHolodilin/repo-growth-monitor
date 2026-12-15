package com.kholodilin.repogrowth.collection.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Cancels in-flight collection work when credentials are revoked. */
@RequiredArgsConstructor
@Repository
public class CollectionCredentialCancelJdbcRepository implements CollectionCredentialCancellations {
  private final JdbcTemplate jdbc;

  @Override
  public int cancelActiveRequestsForCredentialRef(String credentialRef) {
    return jdbc.update(
        """
        UPDATE collection_request
        SET state='CANCELLED', completed_at=clock_timestamp()
        WHERE state='ACTIVE' AND credential_ref=?
        """,
        credentialRef);
  }

  @Override
  public int cancelActiveTasksForCredentialRef(String credentialRef) {
    return jdbc.update(
        """
        UPDATE collection_task t
        SET state='CANCELLED', completed_at=clock_timestamp()
        FROM collection_request r
        WHERE r.id=t.request_id
          AND r.credential_ref=?
          AND t.state IN ('READY','ACCEPTED','RUNNING','RETRY')
        """,
        credentialRef);
  }

  @Override
  public int cancelActiveAttemptsForCredentialRef(String credentialRef) {
    return jdbc.update(
        """
        UPDATE collection_attempt a
        SET state='CANCELLED', completed_at=clock_timestamp()
        FROM collection_task t
        JOIN collection_request r ON r.id=t.request_id
        WHERE a.task_id=t.id
          AND r.credential_ref=?
          AND a.state IN ('ASSIGNED','ACCEPTED','RUNNING')
        """,
        credentialRef);
  }

  @Override
  public int blockDispatchForCredentialRef(String credentialRef) {
    return jdbc.update(
        """
        UPDATE collector_dispatch d
        SET state='BLOCKED', last_error='CREDENTIAL_CANCELLED', locked_by=NULL, locked_until=NULL
        FROM collection_attempt a
        JOIN collection_task t ON t.id=a.task_id
        JOIN collection_request r ON r.id=t.request_id
        WHERE d.attempt_id=a.public_id
          AND a.state='CANCELLED'
          AND r.credential_ref=?
        """,
        credentialRef);
  }

  @Override
  public int cancelActiveRequestsForOwnerRepositories(long ownerId) {
    return jdbc.update(
        """
        UPDATE collection_request r
        SET state='CANCELLED', completed_at=clock_timestamp()
        WHERE r.state='ACTIVE'
          AND r.repository_id IN (SELECT id FROM repository WHERE owner_id=?)
        """,
        ownerId);
  }

  @Override
  public int cancelActiveTasksForOwnerRepositories(long ownerId) {
    return jdbc.update(
        """
        UPDATE collection_task t
        SET state='CANCELLED', completed_at=clock_timestamp()
        FROM collection_request r
        WHERE r.id=t.request_id
          AND r.repository_id IN (SELECT id FROM repository WHERE owner_id=?)
          AND t.state IN ('READY','ACCEPTED','RUNNING','RETRY')
        """,
        ownerId);
  }

  @Override
  public int cancelActiveAttemptsForOwnerRepositories(long ownerId) {
    return jdbc.update(
        """
        UPDATE collection_attempt a
        SET state='CANCELLED', completed_at=clock_timestamp()
        FROM collection_task t
        JOIN collection_request r ON r.id=t.request_id
        WHERE a.task_id=t.id
          AND r.repository_id IN (SELECT id FROM repository WHERE owner_id=?)
          AND a.state IN ('ASSIGNED','ACCEPTED','RUNNING')
        """,
        ownerId);
  }

  @Override
  public int blockDispatchForOwnerRepositories(long ownerId) {
    return jdbc.update(
        """
        UPDATE collector_dispatch d
        SET state='BLOCKED', last_error='CREDENTIAL_CANCELLED', locked_by=NULL, locked_until=NULL
        FROM collection_attempt a
        JOIN collection_task t ON t.id=a.task_id
        JOIN collection_request r ON r.id=t.request_id
        WHERE d.attempt_id=a.public_id
          AND a.state='CANCELLED'
          AND r.repository_id IN (SELECT id FROM repository WHERE owner_id=?)
        """,
        ownerId);
  }
}

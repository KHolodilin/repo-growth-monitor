package com.kholodilin.repogrowth.credentials.repository;

import com.kholodilin.repogrowth.common.repository.SqlTime;
import com.kholodilin.repogrowth.credentials.model.CredentialLeaseRow;
import com.kholodilin.repogrowth.credentials.model.EncryptedCredential;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Persistence for credential vault rows, bindings, discovery scopes, and lease resolution. */
@Repository
public class CredentialJdbcRepository {

  private final JdbcTemplate jdbc;

  public CredentialJdbcRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public boolean hasActiveCredential() {
    try {
      return !jdbc.queryForList("SELECT 1 FROM github_credential WHERE NOT revoked LIMIT 1")
          .isEmpty();
    } catch (DataAccessException e) {
      return false;
    }
  }

  public void ensureCredentialRow(String ref) {
    jdbc.update(
        "INSERT INTO github_credential(ref,current_version) VALUES (?,0) ON CONFLICT(ref) DO NOTHING",
        ref);
  }

  public Map<String, Object> lockCredentialByRef(String ref) {
    return jdbc.queryForMap(
        "SELECT id,current_version,quota_identity FROM github_credential WHERE ref=? FOR UPDATE",
        ref);
  }

  public void insertCredentialVersion(
      long credentialId, long version, EncryptedCredential encrypted, Instant expiresAt) {
    jdbc.update(
        "INSERT INTO github_credential_version(credential_id,version,key_id,nonce,ciphertext,expires_at) VALUES (?,?,?,?,?,?)",
        credentialId,
        version,
        encrypted.keyId(),
        encrypted.nonce(),
        encrypted.ciphertext(),
        expiresAt == null ? null : Timestamp.from(expiresAt));
  }

  public void activateCredentialVersion(long credentialId, long version) {
    jdbc.update(
        "UPDATE github_credential SET current_version=?,revoked=false,updated_at=clock_timestamp() WHERE id=?",
        version,
        credentialId);
  }

  public void updateQuotaIdentity(long credentialId, String identity) {
    jdbc.update("UPDATE github_credential SET quota_identity=? WHERE id=?", identity, credentialId);
  }

  public void updateOwnerMetadata(
      long credentialId, long ownerId, String name, String description, Long createdByUserId) {
    jdbc.update(
        """
        UPDATE github_credential
        SET owner_id=?, name=?, description=?, created_by_user_id=COALESCE(?, created_by_user_id),
            updated_at=clock_timestamp()
        WHERE id=?
        """,
        ownerId,
        name,
        description,
        createdByUserId,
        credentialId);
  }

  public void updateUserMetadata(
      long credentialId, long userId, String name, String description, Long createdByUserId) {
    jdbc.update(
        """
        UPDATE github_credential
        SET user_id=?, name=?, description=?, created_by_user_id=COALESCE(?, created_by_user_id),
            updated_at=clock_timestamp()
        WHERE id=?
        """,
        userId,
        name,
        description,
        createdByUserId,
        credentialId);
  }

  public Optional<Map<String, Object>> activeOwnerCredential(long ownerId) {
    var rows =
        jdbc.queryForList(
            """
            SELECT c.id, c.ref, c.owner_id, c.name, c.description, c.current_version, c.revoked,
                   c.created_by_user_id, v.expires_at
            FROM github_credential c
            LEFT JOIN github_credential_version v
              ON v.credential_id=c.id AND v.version=c.current_version
            WHERE c.owner_id=? AND NOT c.revoked
            LIMIT 1
            """,
            ownerId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<Map<String, Object>> activeUserCredential(long userId) {
    var rows =
        jdbc.queryForList(
            """
            SELECT c.id, c.ref, c.user_id, c.name, c.description, c.current_version, c.revoked,
                   c.created_by_user_id, v.expires_at
            FROM github_credential c
            LEFT JOIN github_credential_version v
              ON v.credential_id=c.id AND v.version=c.current_version
            WHERE c.user_id=? AND NOT c.revoked
            LIMIT 1
            """,
            userId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<Long> userIdForCredentialRef(String ref) {
    var rows =
        jdbc.queryForList(
            """
            SELECT user_id FROM github_credential
            WHERE ref=? AND NOT revoked AND user_id IS NOT NULL
            LIMIT 1
            """,
            Long.class,
            ref);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<Map<String, Object>> lockActiveOwnerCredential(long ownerId) {
    var rows =
        jdbc.queryForList(
            """
            SELECT id, ref, owner_id, name, description, current_version, revoked, created_by_user_id
            FROM github_credential
            WHERE owner_id=? AND NOT revoked
            FOR UPDATE
            """,
            ownerId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<Map<String, Object>> lockActiveUserCredential(long userId) {
    var rows =
        jdbc.queryForList(
            """
            SELECT id, ref, user_id, name, description, current_version, revoked, created_by_user_id
            FROM github_credential
            WHERE user_id=? AND NOT revoked
            FOR UPDATE
            """,
            userId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<Map<String, Object>> lockCredentialRowByRef(String ref) {
    var rows =
        jdbc.queryForList(
            """
            SELECT id, ref, owner_id, user_id, name, description, current_version, revoked,
                   created_by_user_id, quota_identity
            FROM github_credential
            WHERE ref=?
            FOR UPDATE
            """,
            ref);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public List<Long> repositoryIdsForOwner(long ownerId) {
    return jdbc.queryForList(
        "SELECT id FROM repository WHERE owner_id=? ORDER BY id", Long.class, ownerId);
  }

  public void clearBindingsForCredential(long credentialId) {
    jdbc.update("DELETE FROM repository_credential WHERE credential_id=?", credentialId);
  }

  public int cancelActiveRequestsForCredentialRef(String credentialRef) {
    return jdbc.update(
        """
        UPDATE collection_request
        SET state='CANCELLED', completed_at=clock_timestamp()
        WHERE state='ACTIVE' AND credential_ref=?
        """,
        credentialRef);
  }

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

  public boolean repositoryExistsForUpdate(long repositoryId) {
    return !jdbc.queryForList(
            "SELECT id FROM repository WHERE id=? FOR UPDATE", Long.class, repositoryId)
        .isEmpty();
  }

  public void lockRepositoryForUpdate(long repositoryId) {
    jdbc.queryForList("SELECT id FROM repository WHERE id=? FOR UPDATE", Long.class, repositoryId);
  }

  public Optional<Long> activeCredentialIdByRef(String ref) {
    var rows =
        jdbc.queryForList(
            "SELECT id FROM github_credential WHERE ref=? AND NOT revoked FOR SHARE",
            Long.class,
            ref);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public void upsertRepositoryBinding(long repositoryId, long credentialId, UUID context) {
    jdbc.update(
        "INSERT INTO repository_credential(repository_id,credential_id,authorization_context) VALUES (?,?,?) ON CONFLICT(repository_id) DO UPDATE SET credential_id=excluded.credential_id,authorization_context=excluded.authorization_context,updated_at=clock_timestamp()",
        repositoryId,
        credentialId,
        context);
  }

  public boolean revokeByRef(String ref) {
    return jdbc.update(
            "UPDATE github_credential SET revoked=true,updated_at=clock_timestamp() WHERE ref=?",
            ref)
        == 1;
  }

  public long repositoryBindingCount(long repositoryId) {
    Long count =
        jdbc.queryForObject(
            "SELECT count(*) FROM repository_credential WHERE repository_id=?",
            Long.class,
            repositoryId);
    return count == null ? 0L : count;
  }

  public List<Map<String, Object>> activeRepositoryBinding(long repositoryId) {
    return jdbc.queryForList(
        "SELECT b.authorization_context,c.ref FROM repository_credential b JOIN github_credential c ON c.id=b.credential_id WHERE b.repository_id=? AND NOT c.revoked",
        repositoryId);
  }

  public Optional<Long> lockActiveCredentialIdByRef(String ref) {
    var rows =
        jdbc.queryForList(
            "SELECT id FROM github_credential WHERE ref=? AND NOT revoked FOR UPDATE",
            Long.class,
            ref);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public List<Map<String, Object>> discoveryScopes(long credentialId) {
    return jdbc.queryForList(
        "SELECT authorization_context FROM credential_discovery_scope WHERE credential_id=?",
        credentialId);
  }

  public void insertDiscoveryScope(long credentialId, UUID context) {
    jdbc.update(
        "INSERT INTO credential_discovery_scope(credential_id,authorization_context) VALUES (?,?)",
        credentialId,
        context);
  }

  public void shareLockCollectionRequestForTask(UUID taskPublicId) {
    jdbc.queryForList(
        "SELECT r.id FROM collection_request r JOIN collection_task t ON t.request_id=r.id WHERE t.public_id=? FOR SHARE OF r",
        Long.class,
        taskPublicId);
  }

  public void shareLockCollectionTask(UUID taskPublicId) {
    jdbc.queryForList(
        "SELECT id FROM collection_task WHERE public_id=? FOR SHARE", Long.class, taskPublicId);
  }

  public List<CredentialLeaseRow> resolveLeaseRows(UUID taskPublicId, UUID attemptId, String node) {
    return jdbc.query(
        """
        SELECT t.authorization_context,c.ref,c.quota_identity,c.current_version,v.key_id,v.nonce,v.ciphertext,v.expires_at,d.deadline_at
        FROM collection_task t JOIN collection_attempt a ON a.task_id=t.id AND a.public_id=t.current_attempt_id
        JOIN collector_node n ON n.id=a.node_id JOIN collector_dispatch d ON d.attempt_id=a.public_id
        JOIN collection_request r ON r.id=t.request_id
        JOIN github_credential c ON c.ref=t.credential_ref AND NOT c.revoked
        JOIN github_credential_version v ON v.credential_id=c.id AND v.version=c.current_version
        WHERE t.public_id=? AND a.public_id=? AND n.node_key=? AND n.enabled AND r.state='ACTIVE'
          AND a.state IN ('ASSIGNED','ACCEPTED','RUNNING') AND t.state IN ('READY','ACCEPTED','RUNNING','RETRY')
          AND t.authorization_context IS NOT NULL AND t.credential_ref IS NOT NULL
          AND (
            EXISTS (
              SELECT 1 FROM repository_credential b
              WHERE b.repository_id=t.repository_id
                AND b.authorization_context=t.authorization_context
                AND b.credential_id=c.id
            )
            OR EXISTS (
              SELECT 1 FROM credential_discovery_scope s
              WHERE s.credential_id=c.id
                AND s.authorization_context=t.authorization_context
                AND t.task_type IN ('DISCOVER_REPOSITORIES','CHECK_GITHUB_ACCESS')
            )
            OR EXISTS (
              SELECT 1 FROM user_repository_membership m
              JOIN credential_discovery_scope s ON s.credential_id=c.id
              WHERE m.repository_id=t.repository_id
                AND m.credential_ref=c.ref
                AND m.tracking_enabled
                AND s.authorization_context=t.authorization_context
            )
          )
        FOR SHARE OF a,t,r,n,c,v
        """,
        (rs, rowNum) ->
            new CredentialLeaseRow(
                rs.getObject("authorization_context", UUID.class),
                rs.getString("ref"),
                rs.getString("quota_identity"),
                rs.getLong("current_version"),
                rs.getString("key_id"),
                (byte[]) rs.getObject("nonce"),
                (byte[]) rs.getObject("ciphertext"),
                SqlTime.instant(rs.getTimestamp("expires_at")),
                SqlTime.instant(rs.getTimestamp("deadline_at"))),
        taskPublicId,
        attemptId,
        node);
  }
}

package com.kholodilin.repogrowth.credentials.repository;

import com.kholodilin.repogrowth.common.util.SqlTime;
import com.kholodilin.repogrowth.credentials.model.CredentialLeaseRow;
import com.kholodilin.repogrowth.credentials.model.CredentialLockHandle;
import com.kholodilin.repogrowth.credentials.model.EncryptedCredential;
import com.kholodilin.repogrowth.credentials.model.LockedCredentialRow;
import com.kholodilin.repogrowth.credentials.model.OwnerCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.RepositoryCredentialBinding;
import com.kholodilin.repogrowth.credentials.model.UserCredentialMetadata;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** Persistence for credential vault rows, bindings, discovery scopes, and lease resolution. */
@RequiredArgsConstructor
@Repository
public class CredentialJdbcRepository implements CredentialStore {

  private static final RowMapper<LockedCredentialRow> LOCKED_ROW =
      (rs, rowNum) ->
          new LockedCredentialRow(
              rs.getLong("id"),
              rs.getString("ref"),
              rs.getObject("owner_id", Long.class),
              rs.getObject("user_id", Long.class),
              rs.getString("name"),
              rs.getString("description"),
              rs.getLong("current_version"),
              rs.getBoolean("revoked"),
              rs.getObject("created_by_user_id", Long.class),
              rs.getString("quota_identity"));

  private static final RowMapper<OwnerCredentialMetadata> OWNER_METADATA =
      (rs, rowNum) ->
          new OwnerCredentialMetadata(
              rs.getString("ref"),
              rs.getLong("owner_id"),
              rs.getString("name"),
              rs.getString("description"),
              rs.getLong("current_version"),
              rs.getBoolean("revoked"),
              SqlTime.instant(rs.getTimestamp("expires_at")),
              rs.getObject("created_by_user_id", Long.class));

  private static final RowMapper<UserCredentialMetadata> USER_METADATA =
      (rs, rowNum) ->
          new UserCredentialMetadata(
              rs.getString("ref"),
              rs.getLong("user_id"),
              rs.getString("name"),
              rs.getString("description"),
              rs.getLong("current_version"),
              rs.getBoolean("revoked"),
              SqlTime.instant(rs.getTimestamp("expires_at")),
              rs.getObject("created_by_user_id", Long.class));

  private final JdbcTemplate jdbc;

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

  public CredentialLockHandle lockCredentialByRef(String ref) {
    return jdbc.queryForObject(
        "SELECT id,current_version,quota_identity FROM github_credential WHERE ref=? FOR UPDATE",
        (rs, rowNum) ->
            new CredentialLockHandle(
                rs.getLong("id"), rs.getLong("current_version"), rs.getString("quota_identity")),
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

  public Optional<OwnerCredentialMetadata> activeOwnerCredential(long ownerId) {
    var rows =
        jdbc.query(
            """
            SELECT c.id, c.ref, c.owner_id, c.name, c.description, c.current_version, c.revoked,
                   c.created_by_user_id, v.expires_at
            FROM github_credential c
            LEFT JOIN github_credential_version v
              ON v.credential_id=c.id AND v.version=c.current_version
            WHERE c.owner_id=? AND NOT c.revoked
            LIMIT 1
            """,
            OWNER_METADATA,
            ownerId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<UserCredentialMetadata> activeUserCredential(long userId) {
    var rows =
        jdbc.query(
            """
            SELECT c.id, c.ref, c.user_id, c.name, c.description, c.current_version, c.revoked,
                   c.created_by_user_id, v.expires_at
            FROM github_credential c
            LEFT JOIN github_credential_version v
              ON v.credential_id=c.id AND v.version=c.current_version
            WHERE c.user_id=? AND NOT c.revoked
            LIMIT 1
            """,
            USER_METADATA,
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

  public Optional<LockedCredentialRow> lockActiveOwnerCredential(long ownerId) {
    var rows =
        jdbc.query(
            """
            SELECT id, ref, owner_id, user_id, name, description, current_version, revoked,
                   created_by_user_id, quota_identity
            FROM github_credential
            WHERE owner_id=? AND NOT revoked
            FOR UPDATE
            """,
            LOCKED_ROW,
            ownerId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<LockedCredentialRow> lockActiveUserCredential(long userId) {
    var rows =
        jdbc.query(
            """
            SELECT id, ref, owner_id, user_id, name, description, current_version, revoked,
                   created_by_user_id, quota_identity
            FROM github_credential
            WHERE user_id=? AND NOT revoked
            FOR UPDATE
            """,
            LOCKED_ROW,
            userId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public Optional<LockedCredentialRow> lockCredentialRowByRef(String ref) {
    var rows =
        jdbc.query(
            """
            SELECT id, ref, owner_id, user_id, name, description, current_version, revoked,
                   created_by_user_id, quota_identity
            FROM github_credential
            WHERE ref=?
            FOR UPDATE
            """,
            LOCKED_ROW,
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

  public List<RepositoryCredentialBinding> activeRepositoryBinding(long repositoryId) {
    return jdbc.query(
        "SELECT b.authorization_context,c.ref FROM repository_credential b JOIN github_credential c ON c.id=b.credential_id WHERE b.repository_id=? AND NOT c.revoked",
        (rs, rowNum) ->
            new RepositoryCredentialBinding(
                rs.getObject("authorization_context", UUID.class), rs.getString("ref")),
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

  public List<UUID> discoveryScopes(long credentialId) {
    return jdbc.query(
        "SELECT authorization_context FROM credential_discovery_scope WHERE credential_id=?",
        (rs, rowNum) -> rs.getObject("authorization_context", UUID.class),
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

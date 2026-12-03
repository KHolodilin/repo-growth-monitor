package com.kholodilin.repogrowth.credentials.service;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.repogrowth.common.api.*;
import com.kholodilin.repogrowth.credentials.model.CredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.CredentialVaultSettings;
import com.kholodilin.repogrowth.credentials.model.EncryptedCredential;
import com.kholodilin.repogrowth.credentials.model.OwnerCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.UserCredentialMetadata;
import com.kholodilin.repogrowth.credentials.repository.CredentialJdbcRepository;
import java.time.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class CredentialVault {
  /**
   * @deprecated Prefer {@link CredentialMetadata}.
   */
  public record Metadata(
      String ref, long version, boolean revoked, Instant expiresAt, String quotaIdentity) {
    public static Metadata from(CredentialMetadata metadata) {
      return new Metadata(
          metadata.ref(),
          metadata.version(),
          metadata.revoked(),
          metadata.expiresAt(),
          metadata.quotaIdentity());
    }
  }

  private final CredentialJdbcRepository credentials;
  private final TransactionTemplate tx;
  private final CredentialEncryption encryption;
  private final CredentialVaultSettings settings;
  private final Clock clock;

  public CredentialVault(
      CredentialJdbcRepository credentials,
      PlatformTransactionManager tm,
      CredentialVaultSettings settings,
      Clock clock) {
    this.credentials = credentials;
    this.tx = new TransactionTemplate(tm);
    this.settings = settings;
    this.clock = clock;
    encryption = new CredentialEncryption(settings);
  }

  private ApiException denied() {
    return ApiException.forbidden("Credential assignment is not authorized");
  }

  public Metadata rotate(String ref, String token, Instant expiresAt) {
    return rotate(ref, token, expiresAt, null);
  }

  public Metadata rotate(String ref, String token, Instant expiresAt, String quotaIdentity) {
    if (quotaIdentity != null && !quotaIdentity.matches("[A-Za-z0-9_.:-]{1,128}"))
      throw ApiException.validation("Invalid quota identity");
    if (ref == null || !ref.matches("[A-Za-z0-9_-]{1,128}"))
      throw ApiException.validation("Invalid credential input");
    requireValidToken(token);
    final Instant storedExpiry = requireFutureExpiry(expiresAt);
    return tx.execute(status -> {
      credentials.ensureCredentialRow(ref);
      var row = credentials.lockCredentialByRef(ref);
      long id = ((Number) row.get("id")).longValue(),
          version = ((Number) row.get("current_version")).longValue() + 1;
      var encrypted = encryption.encrypt(ref, version, token);
      credentials.insertCredentialVersion(id, version, encrypted, storedExpiry);
      credentials.activateCredentialVersion(id, version);
      String identity = quotaIdentity == null ? (String) row.get("quota_identity") : quotaIdentity;
      credentials.updateQuotaIdentity(id, identity);
      return new Metadata(ref, version, false, storedExpiry, identity);
    });
  }

  public AuthorizationScope bind(long repositoryId, String ref) {
    return tx.execute(status -> {
      if (!credentials.repositoryExistsForUpdate(repositoryId))
        throw ApiException.notFound("Repository not found");
      long credentialId =
          credentials
              .activeCredentialIdByRef(ref)
              .orElseThrow(() -> ApiException.notFound("Active credential not found"));
      UUID context = UUID.randomUUID();
      credentials.upsertRepositoryBinding(repositoryId, credentialId, context);
      return new AuthorizationScope(context.toString(), ref);
    });
  }

  public boolean revoke(String ref) {
    return credentials.revokeByRef(ref);
  }

  public static String ownerRef(long ownerId) {
    return "owner-" + ownerId;
  }

  public static String userRef(long userId) {
    return "user-" + userId;
  }

  public OwnerCredentialMetadata putOwnerToken(
      long ownerId,
      String name,
      String description,
      String token,
      Instant expiresAt,
      Long createdByUserId) {
    if (name == null || name.isBlank() || name.length() > 256)
      throw ApiException.validation("Token name is required");
    if (description != null && description.length() > 4000)
      throw ApiException.validation("Description is too long");
    String ref = ownerRef(ownerId);
    requireValidToken(token);
    final Instant storedExpiry = requireFutureExpiry(expiresAt);
    return tx.execute(status -> {
      var existing = credentials.lockActiveOwnerCredential(ownerId);
      if (existing.isPresent()) {
        throw ApiException.conflict("Owner already has an active credential");
      }
      credentials.ensureCredentialRow(ref);
      var row = credentials.lockCredentialByRef(ref);
      long id = ((Number) row.get("id")).longValue();
      long version = ((Number) row.get("current_version")).longValue() + 1;
      var encrypted = encryption.encrypt(ref, version, token);
      credentials.insertCredentialVersion(id, version, encrypted, storedExpiry);
      credentials.activateCredentialVersion(id, version);
      credentials.updateOwnerMetadata(
          id, ownerId, name.trim(), blankToNull(description), createdByUserId);
      bindAllOwnerRepositories(ownerId, ref);
      return findActiveOwnerCredential(ownerId).orElseThrow();
    });
  }

  public OwnerCredentialMetadata replaceOwnerToken(
      long ownerId, String token, Instant expiresAt, long expectedVersion) {
    requireValidToken(token);
    final Instant storedExpiry = requireFutureExpiry(expiresAt);
    return tx.execute(status -> {
      var existing =
          credentials
              .lockActiveOwnerCredential(ownerId)
              .orElseThrow(() -> ApiException.notFound("Active credential not found"));
      long current = ((Number) existing.get("current_version")).longValue();
      if (current != expectedVersion) throw ApiException.conflict("Credential version conflict");
      String ref = (String) existing.get("ref");
      long id = ((Number) existing.get("id")).longValue();
      long version = current + 1;
      var encrypted = encryption.encrypt(ref, version, token);
      credentials.insertCredentialVersion(id, version, encrypted, storedExpiry);
      credentials.activateCredentialVersion(id, version);
      bindAllOwnerRepositories(ownerId, ref);
      return findActiveOwnerCredential(ownerId).orElseThrow();
    });
  }

  public boolean revokeOwnerToken(long ownerId) {
    return Boolean.TRUE.equals(
        tx.execute(status -> {
          var existing = credentials.lockActiveOwnerCredential(ownerId);
          if (existing.isEmpty()) return false;
          String ref = (String) existing.get().get("ref");
          long id = ((Number) existing.get().get("id")).longValue();
          credentials.cancelActiveAttemptsForCredentialRef(ref);
          credentials.cancelActiveTasksForCredentialRef(ref);
          credentials.cancelActiveRequestsForCredentialRef(ref);
          credentials.cancelActiveAttemptsForOwnerRepositories(ownerId);
          credentials.cancelActiveTasksForOwnerRepositories(ownerId);
          credentials.cancelActiveRequestsForOwnerRepositories(ownerId);
          credentials.clearBindingsForCredential(id);
          credentials.revokeByRef(ref);
          return true;
        }));
  }

  public Optional<OwnerCredentialMetadata> findActiveOwnerCredential(long ownerId) {
    return credentials.activeOwnerCredential(ownerId).map(this::toOwnerMetadata);
  }

  /**
   * Migration helper: attach proven owner ownership to an existing vault ref without rotating the
   * secret. Rejects when another active owner credential already exists under a different ref.
   */
  public OwnerCredentialMetadata attachOwnerToExistingRef(
      long ownerId, String ref, String name, String description, Long createdByUserId) {
    if (ref == null || !ref.matches("[A-Za-z0-9_-]{1,128}"))
      throw ApiException.validation("Invalid credential ref");
    if (name == null || name.isBlank() || name.length() > 256)
      throw ApiException.validation("Token name is required");
    return tx.execute(status -> {
      var other = credentials.lockActiveOwnerCredential(ownerId);
      if (other.isPresent() && !ref.equals(other.get().get("ref")))
        throw ApiException.conflict("Owner already has an active credential");
      var row =
          credentials
              .lockCredentialRowByRef(ref)
              .orElseThrow(() -> ApiException.notFound("Active credential not found"));
      if (Boolean.TRUE.equals(row.get("revoked")))
        throw ApiException.notFound("Active credential not found");
      Object existingOwner = row.get("owner_id");
      if (existingOwner != null && ((Number) existingOwner).longValue() != ownerId)
        throw ApiException.conflict("Credential already belongs to another owner");
      long id = ((Number) row.get("id")).longValue();
      credentials.updateOwnerMetadata(
          id, ownerId, name.trim(), blankToNull(description), createdByUserId);
      bindAllOwnerRepositories(ownerId, ref);
      return findActiveOwnerCredential(ownerId).orElseThrow();
    });
  }

  public void bindAllOwnerRepositories(long ownerId, String ref) {
    long credentialId =
        credentials
            .activeCredentialIdByRef(ref)
            .orElseThrow(() -> ApiException.notFound("Active credential not found"));
    for (Long repositoryId : credentials.repositoryIdsForOwner(ownerId)) {
      if (!credentials.repositoryExistsForUpdate(repositoryId)) continue;
      UUID context = UUID.randomUUID();
      credentials.upsertRepositoryBinding(repositoryId, credentialId, context);
    }
  }

  /**
   * Stores a personal PAT under {@code user-{id}}. Does not write global repository_credential
   * bindings — membership rows are authoritative for user cabinet collect/discover.
   */
  public UserCredentialMetadata putUserToken(
      long userId,
      String name,
      String description,
      String token,
      Instant expiresAt,
      Long createdByUserId) {
    if (name == null || name.isBlank() || name.length() > 256)
      throw ApiException.validation("Token name is required");
    if (description != null && description.length() > 4000)
      throw ApiException.validation("Description is too long");
    String ref = userRef(userId);
    final Instant storedExpiry =
        expiresAt == null ? null : expiresAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    if (storedExpiry != null && !storedExpiry.isAfter(clock.instant()))
      throw ApiException.validation("Token expiry must be in the future");
    if (token == null
        || token.isBlank()
        || token.length() > 4096
        || token.chars().anyMatch(c -> c <= 32 || c == 127))
      throw ApiException.validation("Invalid credential input");
    return tx.execute(status -> {
      var existing = credentials.lockActiveUserCredential(userId);
      if (existing.isPresent()) {
        throw ApiException.conflict("User already has an active credential");
      }
      credentials.ensureCredentialRow(ref);
      var row = credentials.lockCredentialByRef(ref);
      long id = ((Number) row.get("id")).longValue();
      long version = ((Number) row.get("current_version")).longValue() + 1;
      var encrypted = encryption.encrypt(ref, version, token);
      credentials.insertCredentialVersion(id, version, encrypted, storedExpiry);
      credentials.activateCredentialVersion(id, version);
      credentials.updateUserMetadata(
          id, userId, name.trim(), blankToNull(description), createdByUserId);
      return findActiveUserCredential(userId).orElseThrow();
    });
  }

  public UserCredentialMetadata replaceUserToken(
      long userId, String token, Instant expiresAt, long expectedVersion) {
    if (token == null
        || token.isBlank()
        || token.length() > 4096
        || token.chars().anyMatch(c -> c <= 32 || c == 127))
      throw ApiException.validation("Invalid credential input");
    final Instant storedExpiry =
        expiresAt == null ? null : expiresAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    if (storedExpiry != null && !storedExpiry.isAfter(clock.instant()))
      throw ApiException.validation("Token expiry must be in the future");
    return tx.execute(status -> {
      var existing =
          credentials
              .lockActiveUserCredential(userId)
              .orElseThrow(() -> ApiException.notFound("Active credential not found"));
      long current = ((Number) existing.get("current_version")).longValue();
      if (current != expectedVersion) throw ApiException.conflict("Credential version conflict");
      String ref = (String) existing.get("ref");
      long id = ((Number) existing.get("id")).longValue();
      long version = current + 1;
      var encrypted = encryption.encrypt(ref, version, token);
      credentials.insertCredentialVersion(id, version, encrypted, storedExpiry);
      credentials.activateCredentialVersion(id, version);
      return findActiveUserCredential(userId).orElseThrow();
    });
  }

  public boolean revokeUserToken(long userId) {
    return Boolean.TRUE.equals(
        tx.execute(status -> {
          var existing = credentials.lockActiveUserCredential(userId);
          if (existing.isEmpty()) return false;
          String ref = (String) existing.get().get("ref");
          credentials.cancelActiveAttemptsForCredentialRef(ref);
          credentials.cancelActiveTasksForCredentialRef(ref);
          credentials.cancelActiveRequestsForCredentialRef(ref);
          credentials.revokeByRef(ref);
          return true;
        }));
  }

  public Optional<UserCredentialMetadata> findActiveUserCredential(long userId) {
    return credentials.activeUserCredential(userId).map(this::toUserMetadata);
  }

  public Optional<Long> userIdForCredentialRef(String ref) {
    return credentials.userIdForCredentialRef(ref);
  }

  private UserCredentialMetadata toUserMetadata(Map<String, Object> row) {
    Instant expiresAt = null;
    Object rawExpiry = row.get("expires_at");
    if (rawExpiry instanceof java.sql.Timestamp ts) expiresAt = ts.toInstant();
    else if (rawExpiry instanceof Instant instant) expiresAt = instant;
    Long createdBy =
        row.get("created_by_user_id") == null
            ? null
            : ((Number) row.get("created_by_user_id")).longValue();
    return new UserCredentialMetadata(
        (String) row.get("ref"),
        ((Number) row.get("user_id")).longValue(),
        (String) row.get("name"),
        (String) row.get("description"),
        ((Number) row.get("current_version")).longValue(),
        Boolean.TRUE.equals(row.get("revoked")),
        expiresAt,
        createdBy);
  }

  private OwnerCredentialMetadata toOwnerMetadata(Map<String, Object> row) {
    Instant expiresAt = null;
    Object rawExpiry = row.get("expires_at");
    if (rawExpiry instanceof java.sql.Timestamp ts) expiresAt = ts.toInstant();
    else if (rawExpiry instanceof Instant instant) expiresAt = instant;
    Long createdBy =
        row.get("created_by_user_id") == null
            ? null
            : ((Number) row.get("created_by_user_id")).longValue();
    return new OwnerCredentialMetadata(
        (String) row.get("ref"),
        ((Number) row.get("owner_id")).longValue(),
        (String) row.get("name"),
        (String) row.get("description"),
        ((Number) row.get("current_version")).longValue(),
        Boolean.TRUE.equals(row.get("revoked")),
        expiresAt,
        createdBy);
  }

  private static void requireValidToken(String token) {
    if (token == null
        || token.isBlank()
        || token.length() > 4096
        || token.chars().anyMatch(c -> c <= 32 || c == 127)) {
      throw ApiException.validation("Invalid credential input");
    }
  }

  private Instant requireFutureExpiry(Instant expiresAt) {
    Instant storedExpiry =
        expiresAt == null ? null : expiresAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    if (storedExpiry != null && !storedExpiry.isAfter(clock.instant())) {
      throw ApiException.validation("Token expiry must be in the future");
    }
    return storedExpiry;
  }

  private static String blankToNull(String value) {
    if (value == null) return null;
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  @org.springframework.beans.factory.annotation.Value("${rgm.credentials.default-ref:}")
  private String defaultRef = "";

  public AuthorizationScope scope(long repositoryId) {
    return tx.execute(status -> {
      // Serialize first-use binding; an explicit/revoked assignment must never be replaced by a
      // default.
      if (!defaultRef.isBlank()) {
        credentials.lockRepositoryForUpdate(repositoryId);
        if (credentials.repositoryBindingCount(repositoryId) == 0L) bind(repositoryId, defaultRef);
      }
      var rows = credentials.activeRepositoryBinding(repositoryId);
      if (rows.isEmpty())
        throw ApiException.serviceUnavailable("Repository credential is not configured");
      return new AuthorizationScope(
          rows.getFirst().get("authorization_context").toString(),
          (String) rows.getFirst().get("ref"));
    });
  }

  /**
   * Authorization for credential-scoped discovery when no repository binding exists yet. Reuses one
   * durable context per credential so empty-install refresh stays coalescable.
   */
  public AuthorizationScope discoveryScope(String ref) {
    return tx.execute(status -> {
      long credentialId =
          credentials
              .lockActiveCredentialIdByRef(ref)
              .orElseThrow(() -> ApiException.notFound("Active credential not found"));
      var existing = credentials.discoveryScopes(credentialId);
      UUID context;
      if (existing.isEmpty()) {
        context = UUID.randomUUID();
        credentials.insertDiscoveryScope(credentialId, context);
      } else {
        context = (UUID) existing.getFirst().get("authorization_context");
      }
      return new AuthorizationScope(context.toString(), ref);
    });
  }

  public CredentialLease resolve(String node, CredentialRequest request) {
    return tx.execute(status -> {
      credentials.shareLockCollectionRequestForTask(request.jobId());
      credentials.shareLockCollectionTask(request.jobId());
      var rows = credentials.resolveLeaseRows(request.jobId(), request.attemptId(), node);
      if (rows.isEmpty()) throw denied();
      var row = rows.getFirst();
      Instant now = clock.instant();
      Instant deadline = row.deadlineAt();
      Instant expiry = row.expiresAt();
      Instant until = now.plus(settings.cacheLease());
      if (until.isAfter(deadline)) until = deadline;
      if (expiry != null && until.isAfter(expiry)) until = expiry;
      if (!until.isAfter(now)) throw denied();
      String token =
          encryption.decrypt(
              row.ref(),
              row.currentVersion(),
              new EncryptedCredential(row.keyId(), row.nonce(), row.ciphertext()));
      return new CredentialLease(
          CollectorProtocol.VERSION,
          row.authorizationContext().toString(),
          row.ref(),
          Long.toString(row.currentVersion()),
          token,
          expiry,
          until,
          row.quotaIdentity());
    });
  }
}

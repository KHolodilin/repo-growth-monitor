package com.kholodilin.repogrowth.credentials.service;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.repogrowth.common.api.*;
import com.kholodilin.repogrowth.credentials.model.CredentialVaultSettings;
import com.kholodilin.repogrowth.credentials.model.EncryptedCredential;
import com.kholodilin.repogrowth.credentials.model.LockedCredentialRow;
import com.kholodilin.repogrowth.credentials.model.OwnerCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.UserCredentialMetadata;
import com.kholodilin.repogrowth.credentials.repository.CredentialStore;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class CredentialVaultService implements CredentialVault {
  private final CredentialStore credentials;
  private final TransactionTemplate tx;
  private final CredentialEncryption encryption;
  private final CredentialVaultSettings settings;
  private final Clock clock;
  private final CollectionWorkCanceller collectionWork;

  private ApiException denied() {
    return ApiException.forbidden("Credential assignment is not authorized");
  }

  @Override
  public Metadata rotate(String ref, String token, Instant expiresAt) {
    return rotate(ref, token, expiresAt, null);
  }

  @Override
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
      long id = row.id();
      long version = row.currentVersion() + 1;
      var encrypted = encryption.encrypt(ref, version, token);
      credentials.insertCredentialVersion(id, version, encrypted, storedExpiry);
      credentials.activateCredentialVersion(id, version);
      String identity = quotaIdentity == null ? row.quotaIdentity() : quotaIdentity;
      identity = classifyQuotaIdentity(ref, identity);
      credentials.updateQuotaIdentity(id, identity);
      return new Metadata(ref, version, false, storedExpiry, identity);
    });
  }

  /**
   * B2 / TZ §6.1 — an unknown owner, an old {@code github:credential:*} row and a rotation stay on
   * {@code github:unclassified}. Two PATs of one user share the real {@code github:user:*} key and
   * never receive a second budget named after the vault ref.
   */
  static String classifyQuotaIdentity(String ref, String identity) {
    if (ref == null || ref.isBlank() || !isSharedPrincipal(identity)) {
      return "github:unclassified";
    }
    return identity;
  }

  private static boolean isSharedPrincipal(String identity) {
    return identity != null
        && !identity.isBlank()
        && !"github:unclassified".equals(identity)
        && !identity.startsWith("github:credential:");
  }

  @Override
  public AuthorizationScope bind(long repositoryId, String ref) {
    return tx.execute(status -> {
      if (!credentials.repositoryExistsForUpdate(repositoryId))
        throw ApiException.notFound("Repository not found");
      long credentialId =
          credentials
              .activeCredentialIdByRef(ref)
              .orElseThrow(() -> ApiException.notFound("Active credential not found"));
      return bindOrKeep(repositoryId, credentialId, ref);
    });
  }

  private AuthorizationScope bindOrKeep(long repositoryId, long credentialId, String ref) {
    var existing = credentials.activeRepositoryBinding(repositoryId);
    if (!existing.isEmpty() && ref.equals(existing.getFirst().ref())) {
      return new AuthorizationScope(existing.getFirst().authorizationContext().toString(), ref);
    }
    boolean changed = !existing.isEmpty();
    UUID context = UUID.randomUUID();
    credentials.upsertRepositoryBinding(repositoryId, credentialId, context);
    if (changed) {
      collectionWork.replaceStaleRepositoryWork(repositoryId);
    }
    return new AuthorizationScope(context.toString(), ref);
  }

  @Override
  public boolean revoke(String ref) {
    return credentials.revokeByRef(ref);
  }

  @Override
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
    String ref = CredentialVault.ownerRef(ownerId);
    requireValidToken(token);
    final Instant storedExpiry = requireFutureExpiry(expiresAt);
    return tx.execute(status -> {
      var existing = credentials.lockActiveOwnerCredential(ownerId);
      if (existing.isPresent()) {
        throw ApiException.conflict("Owner already has an active credential");
      }
      credentials.ensureCredentialRow(ref);
      var row = credentials.lockCredentialByRef(ref);
      long id = row.id();
      long version = row.currentVersion() + 1;
      var encrypted = encryption.encrypt(ref, version, token);
      credentials.insertCredentialVersion(id, version, encrypted, storedExpiry);
      credentials.activateCredentialVersion(id, version);
      credentials.updateOwnerMetadata(
          id, ownerId, name.trim(), blankToNull(description), createdByUserId);
      credentials.updateQuotaIdentity(id, classifyQuotaIdentity(ref, row.quotaIdentity()));
      bindAllOwnerRepositories(ownerId, ref);
      return findActiveOwnerCredential(ownerId).orElseThrow();
    });
  }

  @Override
  public OwnerCredentialMetadata replaceOwnerToken(
      long ownerId, String token, Instant expiresAt, long expectedVersion) {
    requireValidToken(token);
    final Instant storedExpiry = requireFutureExpiry(expiresAt);
    return tx.execute(status -> {
      var existing =
          credentials
              .lockActiveOwnerCredential(ownerId)
              .orElseThrow(() -> ApiException.notFound("Active credential not found"));
      String ref = advanceLockedCredential(existing, token, storedExpiry, expectedVersion);
      bindAllOwnerRepositories(ownerId, ref);
      return findActiveOwnerCredential(ownerId).orElseThrow();
    });
  }

  @Override
  public boolean revokeOwnerToken(long ownerId) {
    return Boolean.TRUE.equals(
        tx.execute(status -> {
          var existing = credentials.lockActiveOwnerCredential(ownerId);
          if (existing.isEmpty()) return false;
          String ref = existing.get().ref();
          long id = existing.get().id();
          collectionWork.cancelForCredentialRef(ref);
          collectionWork.cancelForOwnerRepositories(ownerId);
          credentials.clearBindingsForCredential(id);
          credentials.revokeByRef(ref);
          return true;
        }));
  }

  @Override
  public Optional<OwnerCredentialMetadata> findActiveOwnerCredential(long ownerId) {
    return credentials.activeOwnerCredential(ownerId);
  }

  /**
   * Migration helper: attach proven owner ownership to an existing vault ref without rotating the
   * secret. Rejects when another active owner credential already exists under a different ref.
   */
  @Override
  public OwnerCredentialMetadata attachOwnerToExistingRef(
      long ownerId, String ref, String name, String description, Long createdByUserId) {
    if (ref == null || !ref.matches("[A-Za-z0-9_-]{1,128}"))
      throw ApiException.validation("Invalid credential ref");
    if (name == null || name.isBlank() || name.length() > 256)
      throw ApiException.validation("Token name is required");
    return tx.execute(status -> {
      var other = credentials.lockActiveOwnerCredential(ownerId);
      if (other.isPresent() && !ref.equals(other.get().ref()))
        throw ApiException.conflict("Owner already has an active credential");
      var row =
          credentials
              .lockCredentialRowByRef(ref)
              .orElseThrow(() -> ApiException.notFound("Active credential not found"));
      if (row.revoked()) throw ApiException.notFound("Active credential not found");
      Long existingOwner = row.ownerId();
      if (existingOwner != null && existingOwner != ownerId)
        throw ApiException.conflict("Credential already belongs to another owner");
      long id = row.id();
      credentials.updateOwnerMetadata(
          id, ownerId, name.trim(), blankToNull(description), createdByUserId);
      bindAllOwnerRepositories(ownerId, ref);
      return findActiveOwnerCredential(ownerId).orElseThrow();
    });
  }

  @Override
  public void bindAllOwnerRepositories(long ownerId, String ref) {
    long credentialId =
        credentials
            .activeCredentialIdByRef(ref)
            .orElseThrow(() -> ApiException.notFound("Active credential not found"));
    for (Long repositoryId : credentials.repositoryIdsForOwner(ownerId)) {
      if (!credentials.repositoryExistsForUpdate(repositoryId)) continue;
      bindOrKeep(repositoryId, credentialId, ref);
    }
  }

  /**
   * Stores a personal PAT under {@code user-{id}}. Does not write global repository_credential
   * bindings — membership rows are authoritative for user cabinet collect/discover.
   */
  @Override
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
    String ref = CredentialVault.userRef(userId);
    requireValidToken(token);
    final Instant storedExpiry = requireFutureExpiry(expiresAt);
    return tx.execute(status -> {
      var existing = credentials.lockActiveUserCredential(userId);
      if (existing.isPresent()) {
        throw ApiException.conflict("User already has an active credential");
      }
      credentials.ensureCredentialRow(ref);
      var row = credentials.lockCredentialByRef(ref);
      long id = row.id();
      long version = row.currentVersion() + 1;
      var encrypted = encryption.encrypt(ref, version, token);
      credentials.insertCredentialVersion(id, version, encrypted, storedExpiry);
      credentials.activateCredentialVersion(id, version);
      credentials.updateUserMetadata(
          id, userId, name.trim(), blankToNull(description), createdByUserId);
      credentials.updateQuotaIdentity(id, classifyQuotaIdentity(ref, row.quotaIdentity()));
      return findActiveUserCredential(userId).orElseThrow();
    });
  }

  @Override
  public UserCredentialMetadata replaceUserToken(
      long userId, String token, Instant expiresAt, long expectedVersion) {
    requireValidToken(token);
    final Instant storedExpiry = requireFutureExpiry(expiresAt);
    return tx.execute(status -> {
      var existing =
          credentials
              .lockActiveUserCredential(userId)
              .orElseThrow(() -> ApiException.notFound("Active credential not found"));
      advanceLockedCredential(existing, token, storedExpiry, expectedVersion);
      return findActiveUserCredential(userId).orElseThrow();
    });
  }

  @Override
  public boolean revokeUserToken(long userId) {
    return Boolean.TRUE.equals(
        tx.execute(status -> {
          var existing = credentials.lockActiveUserCredential(userId);
          if (existing.isEmpty()) return false;
          String ref = existing.get().ref();
          collectionWork.cancelForCredentialRef(ref);
          credentials.revokeByRef(ref);
          return true;
        }));
  }

  @Override
  public Optional<UserCredentialMetadata> findActiveUserCredential(long userId) {
    return credentials.activeUserCredential(userId);
  }

  @Override
  public Optional<Long> userIdForCredentialRef(String ref) {
    return credentials.userIdForCredentialRef(ref);
  }

  /**
   * Bumps {@code current_version} on a locked credential row and activates the new ciphertext.
   * Returns the vault ref for callers that still need to rebinding repositories.
   */
  private String advanceLockedCredential(
      LockedCredentialRow existing, String token, Instant storedExpiry, long expectedVersion) {
    long current = existing.currentVersion();
    if (current != expectedVersion) throw ApiException.conflict("Credential version conflict");
    String ref = existing.ref();
    long id = existing.id();
    long version = current + 1;
    var encrypted = encryption.encrypt(ref, version, token);
    credentials.insertCredentialVersion(id, version, encrypted, storedExpiry);
    credentials.activateCredentialVersion(id, version);
    return ref;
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

  @Override
  public Optional<AuthorizationScope> activeBinding(long repositoryId) {
    return tx.execute(status ->
        credentials.activeRepositoryBinding(repositoryId).stream()
            .findFirst()
            .map(row -> new AuthorizationScope(row.authorizationContext().toString(), row.ref())));
  }

  @Override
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
          rows.getFirst().authorizationContext().toString(), rows.getFirst().ref());
    });
  }

  /**
   * Authorization for credential-scoped discovery when no repository binding exists yet. Reuses one
   * durable context per credential so empty-install refresh stays coalescable.
   */
  @Override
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
        context = existing.getFirst();
      }
      return new AuthorizationScope(context.toString(), ref);
    });
  }

  @Override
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
      String identity = classifyQuotaIdentity(row.ref(), row.quotaIdentity());
      return new CredentialLease(
          CollectorProtocol.VERSION,
          row.authorizationContext().toString(),
          row.ref(),
          Long.toString(row.currentVersion()),
          token,
          expiry,
          until,
          identity);
    });
  }
}

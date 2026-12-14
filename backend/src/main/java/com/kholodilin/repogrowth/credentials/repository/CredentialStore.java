package com.kholodilin.repogrowth.credentials.repository;

import com.kholodilin.repogrowth.credentials.model.CredentialLeaseRow;
import com.kholodilin.repogrowth.credentials.model.CredentialLockHandle;
import com.kholodilin.repogrowth.credentials.model.EncryptedCredential;
import com.kholodilin.repogrowth.credentials.model.LockedCredentialRow;
import com.kholodilin.repogrowth.credentials.model.OwnerCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.RepositoryCredentialBinding;
import com.kholodilin.repogrowth.credentials.model.UserCredentialMetadata;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence port for credential vault rows, bindings, discovery scopes, and lease resolution. */
public interface CredentialStore {
  boolean hasActiveCredential();

  void ensureCredentialRow(String ref);

  CredentialLockHandle lockCredentialByRef(String ref);

  void insertCredentialVersion(
      long credentialId, long version, EncryptedCredential encrypted, Instant expiresAt);

  void activateCredentialVersion(long credentialId, long version);

  void updateQuotaIdentity(long credentialId, String identity);

  void updateOwnerMetadata(
      long credentialId, long ownerId, String name, String description, Long createdByUserId);

  void updateUserMetadata(
      long credentialId, long userId, String name, String description, Long createdByUserId);

  Optional<OwnerCredentialMetadata> activeOwnerCredential(long ownerId);

  Optional<UserCredentialMetadata> activeUserCredential(long userId);

  Optional<Long> userIdForCredentialRef(String ref);

  Optional<LockedCredentialRow> lockActiveOwnerCredential(long ownerId);

  Optional<LockedCredentialRow> lockActiveUserCredential(long userId);

  Optional<LockedCredentialRow> lockCredentialRowByRef(String ref);

  List<Long> repositoryIdsForOwner(long ownerId);

  void clearBindingsForCredential(long credentialId);

  boolean repositoryExistsForUpdate(long repositoryId);

  void lockRepositoryForUpdate(long repositoryId);

  Optional<Long> activeCredentialIdByRef(String ref);

  void upsertRepositoryBinding(long repositoryId, long credentialId, UUID context);

  boolean revokeByRef(String ref);

  long repositoryBindingCount(long repositoryId);

  List<RepositoryCredentialBinding> activeRepositoryBinding(long repositoryId);

  Optional<Long> lockActiveCredentialIdByRef(String ref);

  List<UUID> discoveryScopes(long credentialId);

  void insertDiscoveryScope(long credentialId, UUID context);

  void shareLockCollectionRequestForTask(UUID taskPublicId);

  void shareLockCollectionTask(UUID taskPublicId);

  List<CredentialLeaseRow> resolveLeaseRows(UUID taskPublicId, UUID attemptId, String node);
}

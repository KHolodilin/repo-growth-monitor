package com.kholodilin.repogrowth.credentials.service;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.repogrowth.credentials.model.CredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.OwnerCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.UserCredentialMetadata;
import java.time.Instant;
import java.util.Optional;

/** GitHub credential vault: rotation, binding, discovery scope, and collector lease resolution. */
public interface CredentialVault {
  /**
   * @deprecated Prefer {@link CredentialMetadata}.
   */
  record Metadata(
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

  static String ownerRef(long ownerId) {
    return "owner-" + ownerId;
  }

  static String userRef(long userId) {
    return "user-" + userId;
  }

  Metadata rotate(String ref, String token, Instant expiresAt);

  Metadata rotate(String ref, String token, Instant expiresAt, String quotaIdentity);

  AuthorizationScope bind(long repositoryId, String ref);

  boolean revoke(String ref);

  OwnerCredentialMetadata putOwnerToken(
      long ownerId,
      String name,
      String description,
      String token,
      Instant expiresAt,
      Long createdByUserId);

  OwnerCredentialMetadata replaceOwnerToken(
      long ownerId, String token, Instant expiresAt, long expectedVersion);

  boolean revokeOwnerToken(long ownerId);

  Optional<OwnerCredentialMetadata> findActiveOwnerCredential(long ownerId);

  OwnerCredentialMetadata attachOwnerToExistingRef(
      long ownerId, String ref, String name, String description, Long createdByUserId);

  void bindAllOwnerRepositories(long ownerId, String ref);

  UserCredentialMetadata putUserToken(
      long userId,
      String name,
      String description,
      String token,
      Instant expiresAt,
      Long createdByUserId);

  UserCredentialMetadata replaceUserToken(
      long userId, String token, Instant expiresAt, long expectedVersion);

  boolean revokeUserToken(long userId);

  Optional<UserCredentialMetadata> findActiveUserCredential(long userId);

  Optional<Long> userIdForCredentialRef(String ref);

  AuthorizationScope scope(long repositoryId);

  /**
   * Active binding for a repository, or empty when none is bound. Does not create a binding. Used
   * to refuse a search or topic write when the credential changed after the fetch.
   */
  Optional<AuthorizationScope> activeBinding(long repositoryId);

  AuthorizationScope discoveryScope(String ref);

  CredentialLease resolve(String node, CredentialRequest request);
}

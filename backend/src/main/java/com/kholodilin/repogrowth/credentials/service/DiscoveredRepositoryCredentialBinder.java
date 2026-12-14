package com.kholodilin.repogrowth.credentials.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Routes a discovered repository to a user membership or a vault repository binding. */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class DiscoveredRepositoryCredentialBinder implements DiscoveredRepositoryCredentials {
  private final CredentialVault vault;
  private final UserMembershipService memberships;

  @Override
  public void attachDiscovered(long repositoryId, String credentialRef) {
    var userId = vault.userIdForCredentialRef(credentialRef);
    if (userId.isPresent()) {
      memberships.upsertDiscovered(userId.get(), repositoryId, credentialRef, true);
      return;
    }
    vault.bind(repositoryId, credentialRef);
  }
}

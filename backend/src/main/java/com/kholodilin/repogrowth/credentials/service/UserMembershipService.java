package com.kholodilin.repogrowth.credentials.service;

import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.credentials.model.UserCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.UserRepositoryMembership;
import com.kholodilin.repogrowth.credentials.repository.UserRepositoryMembershipJdbcRepository;
import com.kholodilin.repogrowth.credentials.repository.UserRepositoryMembershipJdbcRepository.MembershipRow;
import com.kholodilin.repogrowth.identity.service.PersonalCabinetSignals;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Personal repository membership for user cabinets (#254). View + credential binding only. */
@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class UserMembershipService implements PersonalCabinetSignals {

  private final UserRepositoryMembershipJdbcRepository memberships;
  private final CredentialVault vault;

  public UserMembershipService(
      UserRepositoryMembershipJdbcRepository memberships, CredentialVault vault) {
    this.memberships = memberships;
    this.vault = vault;
  }

  public List<UserRepositoryMembership> list(long userId) {
    return memberships.listForUser(userId).stream().map(this::toModel).toList();
  }

  public List<Long> repositoryIds(long userId) {
    return memberships.repositoryIdsForUser(userId);
  }

  public int count(long userId) {
    return memberships.countForUser(userId);
  }

  public Optional<UserRepositoryMembership> find(long userId, long repositoryId) {
    return memberships.find(userId, repositoryId).map(this::toModel);
  }

  public UserRepositoryMembership requireMembership(long userId, long repositoryId) {
    return find(userId, repositoryId)
        .orElseThrow(() -> ApiException.notFound("Repository not found"));
  }

  public Optional<UserCredentialMetadata> activeCredential(long userId) {
    return vault.findActiveUserCredential(userId);
  }

  @Override
  public boolean githubAccessConfigured(long userId) {
    return activeCredential(userId).isPresent();
  }

  @Override
  public int trackedRepositoryCount(long userId) {
    // Wire name kept for /me; value is membership size (users do not manage Collect).
    return count(userId);
  }

  public void upsertDiscovered(
      long userId, long repositoryId, String credentialRef, boolean accountAccessible) {
    memberships.upsertDiscovered(userId, repositoryId, credentialRef, accountAccessible);
  }

  private UserRepositoryMembership toModel(MembershipRow row) {
    return new UserRepositoryMembership(
        row.userId(),
        row.repositoryId(),
        row.credentialRef(),
        row.accountAccessible(),
        row.discoveredAt(),
        row.updatedAt());
  }
}

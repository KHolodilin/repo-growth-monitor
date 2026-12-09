package com.kholodilin.repogrowth.portfolio.service;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.service.CollectionRequestService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.credentials.model.UserCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.UserRepositoryMembership;
import com.kholodilin.repogrowth.credentials.service.UserMembershipService;
import com.kholodilin.repogrowth.identity.model.AppUser;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse;

/** Personal cabinet: membership list, scoped refresh, and KPI dashboard (#254). View-only. */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class UserCabinetService {

  public record MembershipRepositoryResponse(
      long id, long githubId, String fullName, String visibility, boolean accountAccessible) {}

  public record RefreshResponse(boolean coalesced, String credentialRef) {}

  private final UserMembershipService memberships;
  private final RepositoryService repositories;
  private final PortfolioDashboardService dashboard;
  private final ObjectProvider<CollectionRequestService> collections;
  private final Clock clock;

  public List<MembershipRepositoryResponse> listRepositories(AppUser user) {
    requireUser(user);
    List<MembershipRepositoryResponse> out = new ArrayList<>();
    for (UserRepositoryMembership row : memberships.list(user.id())) {
      Repository repository = repositories.get(row.repositoryId());
      out.add(
          new MembershipRepositoryResponse(
              repository.id(),
              repository.githubId(),
              repository.fullName(),
              repository.visibility(),
              row.accountAccessible()));
    }
    return out;
  }

  public RefreshResponse refresh(AppUser user) {
    requireUser(user);
    UserCredentialMetadata credential =
        memberships
            .activeCredential(user.id())
            .orElseThrow(
                () -> ApiException.validation("Add a GitHub token before refreshing repositories"));
    CollectionRequestService collection = collections.getIfAvailable();
    if (collection == null) {
      throw ApiException.serviceUnavailable("Collector orchestration is required to refresh");
    }
    var created = collection.refreshForCredential(credential.ref(), LocalDate.now(clock));
    return new RefreshResponse(created.coalesced(), credential.ref());
  }

  public DashboardResponse dashboard(
      AppUser user, String periodParam, Set<Long> administeredOwners) {
    requireUser(user);
    List<Repository> membershipRepos = new ArrayList<>();
    for (Long id : memberships.repositoryIds(user.id())) {
      membershipRepos.add(repositories.get(id));
    }
    return dashboard.dashboardForRepositories(periodParam, membershipRepos, administeredOwners);
  }

  public boolean githubAccessConfigured(long userId) {
    return memberships.activeCredential(userId).isPresent();
  }

  public int trackedRepositoryCount(long userId) {
    return memberships.count(userId);
  }

  public Optional<UserCredentialMetadata> activeCredential(long userId) {
    return memberships.activeCredential(userId);
  }

  private static void requireUser(AppUser user) {
    if (user == null || !user.enabled()) {
      throw ApiException.unauthorized("Authentication required");
    }
  }
}

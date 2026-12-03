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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Personal cabinet: membership list, tracking, scoped refresh, and KPI dashboard (#254). */
@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class UserCabinetService {

  public record MembershipRepositoryResponse(
      long id,
      long githubId,
      String fullName,
      String visibility,
      boolean trackingEnabled,
      boolean accountAccessible) {}

  public record RefreshResponse(boolean coalesced, String credentialRef) {}

  private final UserMembershipService memberships;
  private final RepositoryService repositories;
  private final PortfolioDashboardService dashboard;
  private final ObjectProvider<CollectionRequestService> collections;
  private final Clock clock;

  public UserCabinetService(
      UserMembershipService memberships,
      RepositoryService repositories,
      PortfolioDashboardService dashboard,
      ObjectProvider<CollectionRequestService> collections,
      Clock clock) {
    this.memberships = memberships;
    this.repositories = repositories;
    this.dashboard = dashboard;
    this.collections = collections;
    this.clock = clock;
  }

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
              row.trackingEnabled(),
              row.accountAccessible()));
    }
    return out;
  }

  public MembershipRepositoryResponse setTracking(AppUser user, long repositoryId, boolean enabled) {
    requireUser(user);
    UserRepositoryMembership row = memberships.setTracking(user.id(), repositoryId, enabled);
    if (enabled) {
      CollectionRequestService collection = collections.getIfAvailable();
      if (collection == null) {
        throw ApiException.serviceUnavailable("Collector orchestration is required to track");
      }
      collection.manualForCredential(
          repositoryId, LocalDate.now(clock), row.credentialRef());
    }
    Repository repository = repositories.get(repositoryId);
    return new MembershipRepositoryResponse(
        repository.id(),
        repository.githubId(),
        repository.fullName(),
        repository.visibility(),
        row.trackingEnabled(),
        row.accountAccessible());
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

  public DashboardResponse dashboard(AppUser user, String periodParam) {
    requireUser(user);
    List<Repository> tracked = new ArrayList<>();
    for (Long id : memberships.trackedRepositoryIds(user.id())) {
      tracked.add(repositories.get(id));
    }
    return dashboard.dashboardForRepositories(periodParam, tracked, true);
  }

  public boolean githubAccessConfigured(long userId) {
    return memberships.activeCredential(userId).isPresent();
  }

  public int trackedRepositoryCount(long userId) {
    return memberships.countTracked(userId);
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

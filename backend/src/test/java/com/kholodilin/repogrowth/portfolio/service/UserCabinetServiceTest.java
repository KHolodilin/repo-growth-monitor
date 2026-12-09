package com.kholodilin.repogrowth.portfolio.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.service.CollectionRequestService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.credentials.model.UserCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.UserRepositoryMembership;
import com.kholodilin.repogrowth.credentials.service.UserMembershipService;
import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse;

@ExtendWith(MockitoExtension.class)
class UserCabinetServiceTest {

  @Mock UserMembershipService memberships;
  @Mock RepositoryService repositories;
  @Mock PortfolioDashboardService dashboard;
  @Mock ObjectProvider<CollectionRequestService> collections;
  @Mock CollectionRequestService collection;
  Clock clock = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC);
  UserCabinetService service;

  AppUser user =
      new AppUser(
          9L,
          "github-mock",
          "9",
          "User",
          true,
          Instant.now(),
          Instant.now(),
          Instant.now(),
          List.of(AppRole.USER));

  Repository repo =
      new Repository(
          55L,
          90055L,
          1L,
          "demo",
          "acme/demo",
          null,
          "PRIVATE",
          "main",
          "Java",
          false,
          false,
          1,
          0,
          0,
          0,
          0,
          false,
          null,
          null,
          null,
          null,
          null,
          null,
          Instant.now(),
          Instant.now());

  @BeforeEach
  void setUp() {
    service = new UserCabinetService(memberships, repositories, dashboard, collections, clock);
  }

  @Test
  void listRepositoriesJoinsCatalog() {
    when(memberships.list(9L))
        .thenReturn(
            List.of(
                new UserRepositoryMembership(
                    9L, 55L, "user-9", true, Instant.now(), Instant.now())));
    when(repositories.get(55L)).thenReturn(repo);
    assertThat(service.listRepositories(user))
        .singleElement()
        .satisfies(row -> {
          assertThat(row.fullName()).isEqualTo("acme/demo");
          assertThat(row.accountAccessible()).isTrue();
        });
  }

  @Test
  void refreshRequiresTokenAndOrchestration() {
    when(memberships.activeCredential(9L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.refresh(user)).isInstanceOf(ApiException.class);

    when(memberships.activeCredential(9L))
        .thenReturn(
            Optional.of(
                new UserCredentialMetadata("user-9", 9L, "pat", null, 1L, false, null, 9L)));
    when(collections.getIfAvailable()).thenReturn(null);
    assertThatThrownBy(() -> service.refresh(user)).isInstanceOf(ApiException.class);
  }

  @Test
  void dashboardUsesMembershipRepos() {
    when(memberships.repositoryIds(9L)).thenReturn(List.of(55L));
    when(repositories.get(55L)).thenReturn(repo);
    DashboardResponse response = org.mockito.Mockito.mock(DashboardResponse.class);
    when(dashboard.dashboardForRepositories(eq("30d"), any(), eq(Set.of()))).thenReturn(response);
    assertThat(service.dashboard(user, "30d", Set.of())).isSameAs(response);
    verify(dashboard).dashboardForRepositories(eq("30d"), eq(List.of(repo)), eq(Set.of()));
  }

  @Test
  void requireUserAndHelpers() {
    assertThatThrownBy(() -> service.listRepositories(null)).isInstanceOf(ApiException.class);
    AppUser disabled =
        new AppUser(
            9L,
            "github-mock",
            "9",
            "Blocked",
            false,
            null,
            Instant.now(),
            Instant.now(),
            List.of(AppRole.USER));
    assertThatThrownBy(() -> service.listRepositories(disabled)).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.dashboard(disabled, "7d", Set.of()))
        .isInstanceOf(ApiException.class);

    when(memberships.activeCredential(9L))
        .thenReturn(
            Optional.of(
                new UserCredentialMetadata("user-9", 9L, "pat", null, 1L, false, null, 9L)));
    when(memberships.count(9L)).thenReturn(2);
    assertThat(service.githubAccessConfigured(9L)).isTrue();
    assertThat(service.trackedRepositoryCount(9L)).isEqualTo(2);
    assertThat(service.activeCredential(9L)).isPresent();
    when(memberships.activeCredential(9L)).thenReturn(Optional.empty());
    assertThat(service.githubAccessConfigured(9L)).isFalse();
  }

  @Test
  void refreshSucceeds() {
    when(memberships.activeCredential(9L))
        .thenReturn(
            Optional.of(
                new UserCredentialMetadata("user-9", 9L, "pat", null, 1L, false, null, 9L)));
    when(collections.getIfAvailable()).thenReturn(collection);
    when(collection.refreshForCredential(eq("user-9"), any(LocalDate.class)))
        .thenReturn(
            new CollectionRequestService.Created(java.util.UUID.randomUUID(), List.of(), true));
    assertThat(service.refresh(user).coalesced()).isTrue();
    assertThat(service.refresh(user).credentialRef()).isEqualTo("user-9");
  }
}

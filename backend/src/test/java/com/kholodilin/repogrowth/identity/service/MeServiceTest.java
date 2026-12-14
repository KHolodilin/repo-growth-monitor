package com.kholodilin.repogrowth.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class MeServiceTest {

  UserAccountService users;
  AdminOwnerService adminOwners;
  ObjectProvider<PersonalCabinetSignals> cabinetSignals;
  MeService meService;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    users = mock(UserAccountService.class);
    adminOwners = mock(AdminOwnerService.class);
    cabinetSignals = mock(ObjectProvider.class);
    when(cabinetSignals.getIfAvailable()).thenReturn(null);
    meService = new MeService(users, adminOwners, cabinetSignals);
  }

  @Test
  void anonymousWhenUserMissingOrDisabled() {
    when(users.findById(1L)).thenReturn(Optional.empty());
    assertThat(meService.forUserId(1L, "/login").authenticated()).isFalse();

    when(users.findById(2L))
        .thenReturn(
            Optional.of(
                new AppUser(
                    2L,
                    "mock",
                    "x",
                    "X",
                    false,
                    null,
                    Instant.parse("2026-12-01T00:00:00Z"),
                    Instant.parse("2026-12-01T00:00:00Z"),
                    List.of(AppRole.USER))));
    assertThat(meService.forUserId(2L, "/login").authenticated()).isFalse();
  }

  @Test
  void adminIncludesMutateAndOwnerLoginWithoutCabinet() {
    when(users.findById(1L))
        .thenReturn(
            Optional.of(
                new AppUser(
                    1L,
                    "mock",
                    "admin",
                    "Admin",
                    true,
                    Instant.parse("2026-12-01T00:00:00Z"),
                    Instant.parse("2026-12-01T00:00:00Z"),
                    Instant.parse("2026-12-01T00:00:00Z"),
                    List.of(AppRole.USER, AppRole.ADMIN))));
    when(adminOwners.ownerLogin()).thenReturn(Optional.of("northstar"));

    var me = meService.forUserId(1L, "/login");
    assertThat(me.authenticated()).isTrue();
    assertThat(me.actions()).containsExactly("MUTATE");
    assertThat(me.ownerLogin()).isEqualTo("northstar");
    assertThat(me.githubAccessConfigured()).isFalse();
    assertThat(me.trackedRepositoryCount()).isZero();
  }

  @Test
  void optionalCabinetSignalsAreUsedWhenPresent() {
    PersonalCabinetSignals cabinet = mock(PersonalCabinetSignals.class);
    when(cabinet.githubAccessConfigured(9L)).thenReturn(true);
    when(cabinet.trackedRepositoryCount(9L)).thenReturn(3);
    when(cabinetSignals.getIfAvailable()).thenReturn(cabinet);
    when(users.findById(9L))
        .thenReturn(
            Optional.of(
                new AppUser(
                    9L,
                    "github",
                    "1009",
                    "Newcomer",
                    true,
                    Instant.parse("2026-12-01T00:00:00Z"),
                    Instant.parse("2026-12-01T00:00:00Z"),
                    Instant.parse("2026-12-01T00:00:00Z"),
                    List.of(AppRole.USER))));

    var me = meService.forUserId(9L, "/oauth2/authorization/github");
    assertThat(me.githubAccessConfigured()).isTrue();
    assertThat(me.trackedRepositoryCount()).isEqualTo(3);
    assertThat(me.actions()).isEmpty();
    assertThat(me.ownerLogin()).isNull();
  }
}

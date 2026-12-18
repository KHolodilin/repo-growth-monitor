package com.kholodilin.repogrowth.credentials.configuration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.common.model.DemoUiIds;
import com.kholodilin.repogrowth.credentials.model.OwnerCredentialMetadata;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;

@ExtendWith(MockitoExtension.class)
class OwnerGitHubAccessMockSeedTest {

  @Mock CredentialVault vault;
  @Mock OwnerAdminService ownerAdmins;
  @Mock MockUserCatalog catalog;

  AppUser admin =
      new AppUser(
          1L,
          "mock",
          "admin",
          "Admin",
          true,
          Instant.now(),
          Instant.now(),
          Instant.now(),
          List.of(AppRole.ADMIN));
  AppUser admin2 =
      new AppUser(
          2L,
          "mock",
          "admin2",
          "Admin2",
          true,
          Instant.now(),
          Instant.now(),
          Instant.now(),
          List.of(AppRole.USER));

  @BeforeEach
  void commonStubs() {
    lenient().when(catalog.requireSynced("admin")).thenReturn(admin);
    lenient().when(catalog.requireSynced("admin2")).thenReturn(admin2);
    lenient().when(catalog.find("admin")).thenReturn(Optional.of(mockDef("admin")));
    lenient().when(catalog.find("admin2")).thenReturn(Optional.of(mockDef("admin2")));
    lenient()
        .when(ownerAdmins.findOwnerIdByLogin(DemoUiIds.OWNER_LOGIN))
        .thenReturn(Optional.of(11L));
    lenient()
        .when(ownerAdmins.findOwnerIdByLogin(DemoUiIds.ORBIT_OWNER_LOGIN))
        .thenReturn(Optional.of(22L));
    // Lenient: missing-orbit fails before quasar is resolved.
    lenient()
        .when(ownerAdmins.findOwnerIdByLogin(DemoUiIds.QUASAR_OWNER_LOGIN))
        .thenReturn(Optional.of(33L));
  }

  private static MockUserDefinition mockDef(String username) {
    return new MockUserDefinition(
        username,
        username,
        username,
        true,
        1L,
        username,
        new MockUserDefinition.LegacyIdentity("mock", username));
  }

  private OwnerGitHubAccessMockSeed seed(String defaultRef) {
    return new OwnerGitHubAccessMockSeed(
        vault, ownerAdmins, catalog, defaultRef, "mock-token", Duration.ZERO);
  }

  @Test
  void grantsExclusiveOwnersAndLinksNorthstarCredential() {
    when(vault.findActiveOwnerCredential(11L)).thenReturn(Optional.empty());

    seed("mock-github").run(new DefaultApplicationArguments());

    verify(catalog).syncMissingUsers();
    verify(ownerAdmins).revoke(1L, 22L);
    verify(ownerAdmins).revoke(2L, 11L);
    verify(ownerAdmins).revoke(2L, 33L);
    verify(ownerAdmins).grant(1L, 11L);
    verify(ownerAdmins).grant(1L, 33L);
    verify(ownerAdmins).grant(2L, 22L);
    verify(ownerAdmins, never()).grant(1L, 22L);
    verify(ownerAdmins, never()).grant(2L, 11L);
    verify(vault)
        .attachOwnerToExistingRef(
            eq(11L),
            eq("mock-github"),
            eq("northstar · mock"),
            eq("Seeded mock vault credential linked after proven northstar (demo) ownership"),
            eq(1L));
    verify(vault)
        .rotate(
            eq("mock-github"),
            eq("mock-token"),
            eq(null),
            eq("github:user:" + DemoUiIds.OWNER_GITHUB_ID));
  }

  @Test
  void blankDefaultRefFallsBackToMockGithub() {
    when(vault.findActiveOwnerCredential(11L)).thenReturn(Optional.empty());

    seed("  ").run(new DefaultApplicationArguments());

    verify(vault)
        .attachOwnerToExistingRef(eq(11L), eq("mock-github"), anyString(), anyString(), eq(1L));
  }

  @Test
  void skipsAttachWhenNorthstarAlreadyHasOwnerCredential() {
    when(vault.findActiveOwnerCredential(11L))
        .thenReturn(
            Optional.of(
                new OwnerCredentialMetadata("owner-11", 11L, "n", null, 1L, false, null, 1L)));

    seed("mock-github").run(new DefaultApplicationArguments());

    verify(vault, never())
        .attachOwnerToExistingRef(anyLong(), anyString(), anyString(), anyString(), anyLong());
  }

  @Test
  void attachFailureIsWarnedAndDoesNotAbortSeed() {
    when(vault.findActiveOwnerCredential(11L)).thenReturn(Optional.empty());
    doThrow(new RuntimeException("nope"))
        .when(vault)
        .attachOwnerToExistingRef(anyLong(), anyString(), anyString(), anyString(), anyLong());

    seed(null).run(new DefaultApplicationArguments());

    verify(ownerAdmins).grant(1L, 11L);
    verify(ownerAdmins).grant(1L, 33L);
    verify(ownerAdmins).grant(2L, 22L);
  }

  @Test
  void missingOrbitOwnerFailsFast() {
    when(ownerAdmins.findOwnerIdByLogin(DemoUiIds.ORBIT_OWNER_LOGIN)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> seed("mock-github").run(new DefaultApplicationArguments()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("demo-seed");
  }

  @Test
  void missingQuasarOwnerFailsFast() {
    when(ownerAdmins.findOwnerIdByLogin(DemoUiIds.QUASAR_OWNER_LOGIN)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> seed("mock-github").run(new DefaultApplicationArguments()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("demo-seed");
  }
}

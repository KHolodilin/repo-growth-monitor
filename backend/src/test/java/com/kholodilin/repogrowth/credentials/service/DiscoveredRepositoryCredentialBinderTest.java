package com.kholodilin.repogrowth.credentials.service;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DiscoveredRepositoryCredentialBinderTest {
  CredentialVault vault;
  UserMembershipService memberships;
  DiscoveredRepositoryCredentialBinder binder;

  @BeforeEach
  void setUp() {
    vault = mock(CredentialVault.class);
    memberships = mock(UserMembershipService.class);
    binder = new DiscoveredRepositoryCredentialBinder(vault, memberships);
  }

  @Test
  void personalCredentialsGainAccountAccessibleMembershipWithoutGlobalBinding() {
    when(vault.userIdForCredentialRef("user-9")).thenReturn(Optional.of(9L));

    binder.attachDiscovered(55L, "user-9");

    verify(memberships).upsertDiscovered(9L, 55L, "user-9", true);
    verify(vault, never()).bind(anyLong(), anyString());
  }

  @Test
  void sharedCredentialsBindTheRepository() {
    when(vault.userIdForCredentialRef("owner-7")).thenReturn(Optional.empty());

    binder.attachDiscovered(55L, "owner-7");

    verify(vault).bind(55L, "owner-7");
    verifyNoInteractions(memberships);
  }
}

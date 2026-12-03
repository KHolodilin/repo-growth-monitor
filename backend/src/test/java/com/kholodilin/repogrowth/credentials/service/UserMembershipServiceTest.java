package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.credentials.model.UserCredentialMetadata;
import com.kholodilin.repogrowth.credentials.repository.UserRepositoryMembershipJdbcRepository;
import com.kholodilin.repogrowth.credentials.repository.UserRepositoryMembershipJdbcRepository.MembershipRow;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserMembershipServiceTest {

  @Mock UserRepositoryMembershipJdbcRepository memberships;
  @Mock CredentialVault vault;
  UserMembershipService service;

  UserCredentialMetadata credential =
      new UserCredentialMetadata("user-7", 7L, "pat", null, 1L, false, null, 7L);

  MembershipRow row =
      new MembershipRow(7L, 100L, false, "user-7", true, Instant.now(), Instant.now());

  @BeforeEach
  void setUp() {
    service = new UserMembershipService(memberships, vault);
  }

  @Test
  void listMapsRows() {
    when(memberships.listForUser(7L)).thenReturn(List.of(row));
    assertThat(service.list(7L)).hasSize(1);
    assertThat(service.list(7L).getFirst().repositoryId()).isEqualTo(100L);
  }

  @Test
  void setTrackingRequiresCredentialAndMembership() {
    when(vault.findActiveUserCredential(7L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.setTracking(7L, 100L, true))
        .isInstanceOf(ApiException.class);

    when(vault.findActiveUserCredential(7L)).thenReturn(Optional.of(credential));
    when(memberships.find(7L, 100L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.setTracking(7L, 100L, true))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void setTrackingUpdatesFlag() {
    when(vault.findActiveUserCredential(7L)).thenReturn(Optional.of(credential));
    when(memberships.find(7L, 100L))
        .thenReturn(Optional.of(row))
        .thenReturn(Optional.of(new MembershipRow(7L, 100L, true, "user-7", true, Instant.now(), Instant.now())));
    when(memberships.setTracking(7L, 100L, true, "user-7")).thenReturn(true);
    assertThat(service.setTracking(7L, 100L, true).trackingEnabled()).isTrue();
    verify(memberships).setTracking(7L, 100L, true, "user-7");
  }

  @Test
  void upsertDiscoveredDelegates() {
    service.upsertDiscovered(7L, 100L, "user-7", true);
    verify(memberships).upsertDiscovered(7L, 100L, "user-7", true);
  }

  @Test
  void countTrackedDelegates() {
    when(memberships.countTracked(7L)).thenReturn(3);
    assertThat(service.countTracked(7L)).isEqualTo(3);
  }
}

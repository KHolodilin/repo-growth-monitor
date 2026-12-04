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

  MembershipRow row = new MembershipRow(7L, 100L, "user-7", true, Instant.now(), Instant.now());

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
  void requireMembershipMisses() {
    when(memberships.find(7L, 100L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.requireMembership(7L, 100L)).isInstanceOf(ApiException.class);
  }

  @Test
  void upsertDiscoveredDelegates() {
    service.upsertDiscovered(7L, 100L, "user-7", true);
    verify(memberships).upsertDiscovered(7L, 100L, "user-7", true);
  }

  @Test
  void countAndIdsDelegate() {
    when(memberships.countForUser(7L)).thenReturn(3);
    assertThat(service.count(7L)).isEqualTo(3);
    when(memberships.repositoryIdsForUser(7L)).thenReturn(List.of(100L));
    assertThat(service.repositoryIds(7L)).containsExactly(100L);
  }

  @Test
  void cabinetSignalsUseMembershipCount() {
    when(vault.findActiveUserCredential(7L)).thenReturn(Optional.of(credential));
    assertThat(service.githubAccessConfigured(7L)).isTrue();
    assertThat(service.activeCredential(7L)).contains(credential);
    when(vault.findActiveUserCredential(7L)).thenReturn(Optional.empty());
    assertThat(service.githubAccessConfigured(7L)).isFalse();

    when(memberships.countForUser(7L)).thenReturn(1);
    assertThat(service.trackedRepositoryCount(7L)).isEqualTo(1);

    when(memberships.find(7L, 100L)).thenReturn(Optional.of(row));
    assertThat(service.find(7L, 100L)).isPresent();
    assertThat(service.requireMembership(7L, 100L).repositoryId()).isEqualTo(100L);
  }
}

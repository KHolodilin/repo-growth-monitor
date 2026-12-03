package com.kholodilin.repogrowth.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.OwnerAdminAssignment;
import com.kholodilin.repogrowth.identity.repository.OwnerAdminJdbcRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OwnerAdminServiceTest {

  @Mock OwnerAdminJdbcRepository ownerAdmins;
  @Mock UserAccountService users;
  @InjectMocks OwnerAdminService service;

  @Test
  void grantRequiresExistingUser() {
    when(users.findById(9L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.grant(9L, 1L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("User not found");
  }

  @Test
  void grantAndRevokeDelegate() {
    AppUser user =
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
    when(users.findById(2L)).thenReturn(Optional.of(user));
    when(ownerAdmins.revoke(2L, 7L)).thenReturn(true);
    service.grant(2L, 7L);
    verify(ownerAdmins).grant(2L, 7L);
    assertThat(service.revoke(2L, 7L)).isTrue();
  }

  @Test
  void listAndLookup() {
    OwnerAdminAssignment row = new OwnerAdminAssignment(1L, 90042L, "northstar", "USER", true);
    when(ownerAdmins.listForUser(2L)).thenReturn(List.of(row));
    when(ownerAdmins.findOwnerIdByLogin("northstar")).thenReturn(Optional.of(1L));
    when(ownerAdmins.findOwnerByLogin("northstar")).thenReturn(Optional.of(row));
    when(ownerAdmins.isAdmin(2L, 1L)).thenReturn(true);
    assertThat(service.listForUser(2L)).containsExactly(row);
    assertThat(service.findOwnerIdByLogin("northstar")).contains(1L);
    assertThat(service.findOwnerByLogin("northstar")).contains(row);
    assertThat(service.isAdmin(2L, 1L)).isTrue();
  }
}

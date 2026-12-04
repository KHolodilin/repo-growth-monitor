package com.kholodilin.repogrowth.identity.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.api.ErrorCode;
import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.OwnerAdminAssignment;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

@ExtendWith(MockitoExtension.class)
class AdministrationOperatorAccessAdapterTest {

  @Mock ResourceAccessPolicy access;
  @Mock CurrentUserAccess currentUser;
  @Mock OwnerAdminService ownerAdmins;
  @Mock UserAccountService users;
  @InjectMocks AdministrationOperatorAccessAdapter adapter;

  @AfterEach
  void clearSecurity() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void assignedOwnerIdsReflectsOwnerAdminAssignmentsOnly() {
    assertThat(adapter.assignedOwnerIds()).isEmpty();

    AppUser user =
        new AppUser(
            3L,
            "mock",
            "admin2",
            "Admin2",
            true,
            Instant.now(),
            Instant.now(),
            Instant.now(),
            List.of(AppRole.USER, AppRole.ADMIN));
    AppUserPrincipal principal = new AppUserPrincipal(3L, "Admin2");
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
    when(users.findById(3L)).thenReturn(Optional.of(user));
    when(ownerAdmins.listForUser(3L))
        .thenReturn(
            List.of(
                new OwnerAdminAssignment(10L, 100L, "northstar", "USER", true),
                new OwnerAdminAssignment(11L, 101L, "orbit", "USER", true)));

    assertThat(adapter.assignedOwnerIds()).containsExactlyInAnyOrder(10L, 11L);

    when(ownerAdmins.isAdmin(3L, 10L)).thenReturn(true);
    when(ownerAdmins.isAdmin(3L, 99L)).thenReturn(false);
    adapter.requireOwnerAdmin(10L);
    assertThatThrownBy(() -> adapter.requireOwnerAdmin(99L))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).code())
        .isEqualTo(ErrorCode.NOT_FOUND);
  }
}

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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

@ExtendWith(MockitoExtension.class)
class OwnerAccessPolicyTest {

  @Mock UserAccountService users;
  @Mock OwnerAdminService ownerAdmins;
  @InjectMocks OwnerAccessPolicy policy;

  @Test
  void requireAdminAllowsAssignedUserAnd404sOthers() {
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
            List.of(AppRole.USER));
    AppUserPrincipal principal = new AppUserPrincipal(3L, "Admin2");
    var auth = UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of());
    when(users.findById(3L)).thenReturn(Optional.of(user));
    when(ownerAdmins.isAdmin(3L, 10L)).thenReturn(true);
    when(ownerAdmins.isAdmin(3L, 11L)).thenReturn(false);

    assertThat(policy.requireAdmin(auth, 10L)).isEqualTo(user);
    assertThat(policy.requireAdmin(user, 10L)).isEqualTo(user);
    assertThatThrownBy(() -> policy.requireAdmin(auth, 11L))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).code())
        .isEqualTo(ErrorCode.NOT_FOUND);
    assertThatThrownBy(() -> policy.requireAdmin(user, 11L))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).code())
        .isEqualTo(ErrorCode.NOT_FOUND);
    assertThat(policy.isAdmin(3L, 10L)).isTrue();
  }

  @Test
  void collectionReadsUseAssignmentsAndDoNotInferThemFromInstanceAdmin() {
    Instant now = Instant.now();
    AppUser user =
        new AppUser(4L, "mock", "admin", "Admin", true, now, now, now, List.of(AppRole.ADMIN));
    var auth =
        UsernamePasswordAuthenticationToken.authenticated(
            new AppUserPrincipal(4L, "Admin"), null, List.of());
    when(users.findById(4L)).thenReturn(Optional.of(user));
    when(ownerAdmins.listForUser(4L))
        .thenReturn(List.of(new OwnerAdminAssignment(10L, 100L, "quasar", "USER", true)));
    when(ownerAdmins.isAdmin(4L, 10L)).thenReturn(true);

    assertThat(policy.administeredOwnerIds(null)).isEmpty();
    assertThat(policy.administeredOwnerIds(auth)).containsExactly(10L);
    assertThat(policy.isAdmin(auth, 10L)).isTrue();
    assertThat(policy.isAdmin(auth, 11L)).isFalse();
    assertThat(policy.isAdmin(null, 10L)).isFalse();
  }

  @Test
  void requireAuthenticatedRejectsAnonymousDisabledAndMissing() {
    assertThatThrownBy(() -> policy.requireAuthenticated(null))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).code())
        .isEqualTo(ErrorCode.UNAUTHORIZED);

    var wrong = UsernamePasswordAuthenticationToken.authenticated("x", null, List.of());
    assertThatThrownBy(() -> policy.requireAuthenticated(wrong))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).code())
        .isEqualTo(ErrorCode.UNAUTHORIZED);

    AppUserPrincipal principal = new AppUserPrincipal(9L, "Gone");
    var auth = UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of());
    when(users.findById(9L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> policy.requireAuthenticated(auth))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).code())
        .isEqualTo(ErrorCode.UNAUTHORIZED);

    when(users.findById(9L))
        .thenReturn(
            Optional.of(
                new AppUser(
                    9L,
                    "mock",
                    "gone",
                    "Gone",
                    false,
                    null,
                    Instant.now(),
                    Instant.now(),
                    List.of(AppRole.USER))));
    assertThatThrownBy(() -> policy.requireAuthenticated(auth))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).code())
        .isEqualTo(ErrorCode.UNAUTHORIZED);
  }
}

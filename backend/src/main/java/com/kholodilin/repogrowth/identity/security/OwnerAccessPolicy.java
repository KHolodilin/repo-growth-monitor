package com.kholodilin.repogrowth.identity.security;

import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.OwnerAdminAssignment;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Owner-scoped administration gate for GitHub access. Global {@code ADMIN} alone is never enough;
 * the caller must hold an active user↔owner admin assignment.
 */
@Component
public class OwnerAccessPolicy {

  private final UserAccountService users;
  private final OwnerAdminService ownerAdmins;

  public OwnerAccessPolicy(UserAccountService users, OwnerAdminService ownerAdmins) {
    this.users = users;
    this.ownerAdmins = ownerAdmins;
  }

  public AppUser requireAuthenticated(Authentication authentication) {
    AppUser user = activeUser(authentication);
    if (user == null) {
      throw ApiException.unauthorized("Authentication required");
    }
    return user;
  }

  private AppUser activeUser(Authentication authentication) {
    if (authentication == null
        || !authentication.isAuthenticated()
        || !(authentication.getPrincipal() instanceof AppUserPrincipal principal)) {
      return null;
    }
    return users.findById(principal.userId()).filter(AppUser::enabled).orElse(null);
  }

  /** Verifies the current user may administer {@code ownerId}. Foreign owners surface as 404. */
  public AppUser requireAdmin(Authentication authentication, long ownerId) {
    return requireAdmin(requireAuthenticated(authentication), ownerId);
  }

  /** Verifies {@code user} may administer {@code ownerId}. Foreign owners surface as 404. */
  public AppUser requireAdmin(AppUser user, long ownerId) {
    if (user == null || !user.enabled()) {
      throw ApiException.unauthorized("Authentication required");
    }
    if (!ownerAdmins.isAdmin(user.id(), ownerId)) {
      throw ApiException.notFound("Owner not found");
    }
    return user;
  }

  public boolean isAdmin(long userId, long ownerId) {
    return ownerAdmins.isAdmin(userId, ownerId);
  }

  /** Public reads may include private operational details only under the caller's assignments. */
  public Set<Long> administeredOwnerIds(Authentication authentication) {
    AppUser user = activeUser(authentication);
    return user == null ? Set.of() : administeredOwnerIdsFor(user);
  }

  public Set<Long> administeredOwnerIdsFor(AppUser user) {
    return ownerAdmins.listForUser(user.id()).stream()
        .map(OwnerAdminAssignment::ownerId)
        .collect(Collectors.toUnmodifiableSet());
  }

  public boolean isAdmin(Authentication authentication, long ownerId) {
    AppUser user = activeUser(authentication);
    return user != null && isAdmin(user.id(), ownerId);
  }
}

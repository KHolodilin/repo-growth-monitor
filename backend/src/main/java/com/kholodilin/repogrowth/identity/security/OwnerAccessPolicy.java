package com.kholodilin.repogrowth.identity.security;

import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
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
    if (authentication == null
        || !authentication.isAuthenticated()
        || !(authentication.getPrincipal() instanceof AppUserPrincipal principal)) {
      throw ApiException.unauthorized("Authentication required");
    }
    AppUser user =
        users
            .findById(principal.userId())
            .orElseThrow(() -> ApiException.unauthorized("Authentication required"));
    if (!user.enabled()) {
      throw ApiException.unauthorized("Authentication required");
    }
    return user;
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
}

package com.kholodilin.repogrowth.identity.security;

import com.kholodilin.repogrowth.administration.service.OperatorAccess;
import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.OwnerAdminAssignment;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Identity implementation of administration's operator port. */
@Component
public class AdministrationOperatorAccessAdapter implements OperatorAccess {
  private final ResourceAccessPolicy access;
  private final CurrentUserAccess currentUser;
  private final OwnerAdminService ownerAdmins;
  private final UserAccountService users;

  public AdministrationOperatorAccessAdapter(
      ResourceAccessPolicy access,
      CurrentUserAccess currentUser,
      OwnerAdminService ownerAdmins,
      UserAccountService users) {
    this.access = access;
    this.currentUser = currentUser;
    this.ownerAdmins = ownerAdmins;
    this.users = users;
  }

  @Override
  public boolean canSeePrivateRepositories() {
    return currentUser.canSeePrivateRepositories();
  }

  @Override
  public void requireMutate(long repositoryId) {
    access.requireAction(
        repositoryId,
        ResourceAccessPolicy.ResourceAction.MUTATE,
        PublicationService.Module.DASHBOARD);
  }

  @Override
  public long userId(Object principal) {
    return ((AppUserPrincipal) principal).userId();
  }

  @Override
  public Set<Long> assignedOwnerIds() {
    AppUser user = currentAppUser();
    if (user == null) {
      return Set.of();
    }
    return ownerAdmins.listForUser(user.id()).stream()
        .map(OwnerAdminAssignment::ownerId)
        .collect(Collectors.toUnmodifiableSet());
  }

  @Override
  public void requireOwnerAdmin(long ownerId) {
    AppUser user = currentAppUser();
    if (user == null || !user.enabled()) {
      throw ApiException.unauthorized("Authentication required");
    }
    if (!ownerAdmins.isAdmin(user.id(), ownerId)) {
      throw ApiException.notFound("Owner not found");
    }
  }

  private AppUser currentAppUser() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null
        || !auth.isAuthenticated()
        || !(auth.getPrincipal() instanceof AppUserPrincipal principal)) {
      return null;
    }
    return users.findById(principal.userId()).orElse(null);
  }
}

package com.kholodilin.repogrowth.collection.controller;

import com.kholodilin.repogrowth.collection.service.CollectionStatusService;
import com.kholodilin.repogrowth.collection.service.CollectionStatusService.CollectionStatusResponse;
import com.kholodilin.repogrowth.common.api.ApiSurface;
import com.kholodilin.repogrowth.identity.model.OwnerAdminAssignment;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.CurrentUserAccess;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Compact collection status for header UI ({@link ApiSurface#RESOURCE}). Layout must not poll the
 * full admin dashboard for progress. Admin callers only see repositories under their {@code
 * owner_admin} assignments.
 */
@RestController
@RequestMapping("/api/v1")
public class CollectionStatusController {

  private final CollectionStatusService status;
  private final CurrentUserAccess currentUser;
  private final OwnerAdminService ownerAdmins;

  public CollectionStatusController(
      CollectionStatusService status,
      CurrentUserAccess currentUser,
      OwnerAdminService ownerAdmins) {
    this.status = status;
    this.currentUser = currentUser;
    this.ownerAdmins = ownerAdmins;
  }

  @GetMapping("/collection-status")
  public CollectionStatusResponse collectionStatus(
      @RequestParam(required = false) String owner, Authentication authentication) {
    boolean includePrivate = currentUser.canSeePrivateRepositories();
    Set<Long> manageableOwnerIds = includePrivate ? assignedOwnerIds(authentication) : null;
    return status.status(owner, includePrivate, manageableOwnerIds);
  }

  private Set<Long> assignedOwnerIds(Authentication authentication) {
    if (authentication == null
        || !(authentication.getPrincipal() instanceof AppUserPrincipal principal)) {
      return Set.of();
    }
    return ownerAdmins.listForUser(principal.userId()).stream()
        .map(OwnerAdminAssignment::ownerId)
        .collect(Collectors.toUnmodifiableSet());
  }
}

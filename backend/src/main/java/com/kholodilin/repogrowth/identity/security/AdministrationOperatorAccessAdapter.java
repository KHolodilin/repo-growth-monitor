package com.kholodilin.repogrowth.identity.security;

import com.kholodilin.repogrowth.administration.service.OperatorAccess;
import com.kholodilin.repogrowth.administration.service.PublicationService;
import org.springframework.stereotype.Component;

/** Identity implementation of administration's operator port. */
@Component
public class AdministrationOperatorAccessAdapter implements OperatorAccess {
  private final ResourceAccessPolicy access;
  private final CurrentUserAccess currentUser;

  public AdministrationOperatorAccessAdapter(
      ResourceAccessPolicy access, CurrentUserAccess currentUser) {
    this.access = access;
    this.currentUser = currentUser;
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
}

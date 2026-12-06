package com.kholodilin.repogrowth.identity.security;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.service.CatalogResourceAccess;
import com.kholodilin.repogrowth.catalog.service.PublicationAccess;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Identity implementation of catalog's access port — keeps catalog free of identity imports. */
@Component
public class CatalogResourceAccessAdapter implements CatalogResourceAccess {
  private final ResourceAccessPolicy access;
  private final CurrentUserAccess currentUser;
  private final OwnerAccessPolicy ownerAccess;

  public CatalogResourceAccessAdapter(
      ResourceAccessPolicy access, CurrentUserAccess currentUser, OwnerAccessPolicy ownerAccess) {
    this.access = access;
    this.currentUser = currentUser;
    this.ownerAccess = ownerAccess;
  }

  @Override
  public void requireReadable(long repositoryId, PublicationAccess.Module module) {
    access.requireReadable(repositoryId, PublicationService.Module.valueOf(module.name()));
  }

  @Override
  public List<Long> filterReadable(
      Collection<Long> repositoryIds, PublicationAccess.Module module) {
    return access.filterReadable(repositoryIds, PublicationService.Module.valueOf(module.name()));
  }

  @Override
  public boolean canSeePrivateRepositories() {
    return currentUser.canSeePrivateRepositories();
  }

  @Override
  public boolean canSeeCollectionStatus(long ownerId) {
    return ownerAccess.isAdmin(SecurityContextHolder.getContext().getAuthentication(), ownerId);
  }
}

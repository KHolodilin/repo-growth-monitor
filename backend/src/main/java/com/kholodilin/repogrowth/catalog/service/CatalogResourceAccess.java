package com.kholodilin.repogrowth.catalog.service;

import java.util.Collection;
import java.util.List;

/**
 * Catalog-owned access checks for resource reads. Identity implements this so catalog controllers
 * never import the identity package (breaks catalog↔identity↔administration cycles).
 */
public interface CatalogResourceAccess {
  void requireReadable(long repositoryId, PublicationAccess.Module module);

  List<Long> filterReadable(Collection<Long> repositoryIds, PublicationAccess.Module module);

  boolean canSeePrivateRepositories();

  boolean canSeeCollectionStatus(long ownerId);
}

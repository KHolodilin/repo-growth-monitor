package com.kholodilin.repogrowth.catalog.service;

import java.util.Collection;
import java.util.List;

/**
 * Catalog-facing publication gate. Implemented by administration's {@code PublicationService} so
 * catalog/portfolio never import the administration package for allow-checks.
 */
public interface PublicationAccess {
  enum Module {
    DASHBOARD,
    TRAFFIC,
    REFERRERS,
    PATHS,
    TOPICS
  }

  boolean allows(long repositoryId, Module module);

  List<Long> filterReadable(Collection<Long> repositoryIds, Module module);

  boolean queryEligible(long queryId);

  record Resolved(long ownerId, Long repositoryId, String canonicalPath, boolean redirect) {}

  Resolved resolve(String path);
}

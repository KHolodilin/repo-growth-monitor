package com.kholodilin.repogrowth.catalog.service;

import java.time.LocalDate;

/**
 * Catalog-owned hook for enabling tracking. Collection implements this so catalog never depends on
 * the collection package.
 */
public interface RepositoryTrackingCommands {
  void onTrackingEnabled(long repositoryId, LocalDate businessDate);
}

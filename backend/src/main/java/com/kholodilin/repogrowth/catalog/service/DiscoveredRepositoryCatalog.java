package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import java.time.Instant;

/**
 * Catalog-owned write contract for repositories reported by discovery. Collection consumes this
 * port; {@link CatalogSnapshotApply} implements it.
 */
public interface DiscoveredRepositoryCatalog {
  CatalogSnapshotApply.DiscoveredApplyResult upsertDiscovered(
      RepositoryObservation remote, Instant observedAt);
}

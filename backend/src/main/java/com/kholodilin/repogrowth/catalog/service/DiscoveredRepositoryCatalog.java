package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import java.time.Instant;

/**
 * Catalog-owned write contract for repositories reported by discovery. Collection consumes this
 * port; {@link CatalogSnapshotApply} implements it.
 */
public interface DiscoveredRepositoryCatalog {
  /**
   * Upserts the discovered repository and returns its internal repository id. Callers already hold
   * {@code remote} and must not rely on the catalog echoing it back.
   */
  long upsertDiscovered(RepositoryObservation remote, Instant observedAt);
}

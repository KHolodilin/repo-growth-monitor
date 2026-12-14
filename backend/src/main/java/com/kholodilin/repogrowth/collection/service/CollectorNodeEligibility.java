package com.kholodilin.repogrowth.collection.service;

/**
 * Read-only view of collector node eligibility (health / observation freshness). Separated from
 * monitor tick / recovery / ingestion so schedulers and status checks do not depend on the full
 * monitor cycle.
 */
public interface CollectorNodeEligibility {

  /**
   * Whether {@code nodeKey} is healthy enough to receive new work. When recovery probing is
   * disabled, every configured node is treated as eligible.
   */
  boolean eligible(String nodeKey);
}

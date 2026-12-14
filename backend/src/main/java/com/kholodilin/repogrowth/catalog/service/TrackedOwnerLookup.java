package com.kholodilin.repogrowth.catalog.service;

import java.util.Optional;

/**
 * Catalog-owned read contract for the owner with the most tracked repositories. Identity consumes
 * this port instead of reading catalog tables.
 */
public interface TrackedOwnerLookup {
  Optional<String> mostTrackedOwnerLogin();
}

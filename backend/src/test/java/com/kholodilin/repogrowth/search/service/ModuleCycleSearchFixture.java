package com.kholodilin.repogrowth.search.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.service.ModuleCycleCatalogFixture;

/**
 * Intentionally illegal ArchUnit fixture: search half of a catalog <-> search module cycle. Never a
 * production type or a test suite.
 */
@ArchitectureFixture("illegal: search half of a catalog <-> search module cycle")
public final class ModuleCycleSearchFixture {
  @SuppressWarnings("unused")
  private ModuleCycleCatalogFixture catalog;
}

package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.search.service.ModuleCycleSearchFixture;

/**
 * Intentionally illegal ArchUnit fixture: catalog half of a catalog <-> search module cycle. Never
 * a production type or a test suite.
 */
@ArchitectureFixture("illegal: catalog half of a catalog <-> search module cycle")
public final class ModuleCycleCatalogFixture {
  @SuppressWarnings("unused")
  private ModuleCycleSearchFixture search;
}

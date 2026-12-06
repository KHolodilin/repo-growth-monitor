package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.search.service.SearchQueryService;

/**
 * Intentionally illegal ArchUnit fixture: catalog depending on a search service outside
 * CrossModuleContracts. Never a production type or a test suite.
 */
@ArchitectureFixture("illegal: catalog depending on a search service outside CrossModuleContracts")
public final class CrossModuleContractViolationFixture {
  @SuppressWarnings("unused")
  private SearchQueryService searchQueries;
}

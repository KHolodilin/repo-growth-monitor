package com.kholodilin.repogrowth.search.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import java.util.List;

/**
 * Legal ArchUnit fixture: search using allowlisted catalog model and RepositoryService. Never a
 * production type or a test suite.
 */
@ArchitectureFixture("legal: search using allowlisted catalog model and RepositoryService")
public final class CrossModuleContractAllowedFixture {
  @SuppressWarnings("unused")
  private RepositoryService repositories;

  @SuppressWarnings("unused")
  private List<Repository> rows;
}

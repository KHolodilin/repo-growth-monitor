package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import java.util.List;

/**
 * Intentionally illegal ArchUnit fixture: foreign repository only as a List type argument. Never a
 * production type or a test suite.
 */
@ArchitectureFixture("illegal: foreign repository only as a List type argument")
public final class ForeignRepositoryListFixture {
  @SuppressWarnings("unused")
  private List<RepositoryJdbcRepository> repositories;
}

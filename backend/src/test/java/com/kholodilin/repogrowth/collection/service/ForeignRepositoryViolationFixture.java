package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;

/**
 * Intentionally illegal ArchUnit fixture: foreign repository as a field. Never a production type or
 * a test suite.
 */
@ArchitectureFixture("illegal: foreign repository as a field")
public final class ForeignRepositoryViolationFixture {
  @SuppressWarnings("unused")
  private final RepositoryJdbcRepository repository;

  ForeignRepositoryViolationFixture(RepositoryJdbcRepository repository) {
    this.repository = repository;
  }
}

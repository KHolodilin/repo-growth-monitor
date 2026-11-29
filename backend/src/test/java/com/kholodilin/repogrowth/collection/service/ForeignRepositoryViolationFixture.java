package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;

/**
 * Intentionally illegal fixture for ArchUnit effectiveness checks only. Not a production type and
 * not executed as a test suite.
 */
public final class ForeignRepositoryViolationFixture {
  @SuppressWarnings("unused")
  private final RepositoryJdbcRepository repository;

  ForeignRepositoryViolationFixture(RepositoryJdbcRepository repository) {
    this.repository = repository;
  }
}

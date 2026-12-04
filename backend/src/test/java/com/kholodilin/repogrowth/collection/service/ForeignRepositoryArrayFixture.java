package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;

/**
 * Intentionally illegal ArchUnit fixture: foreign repository as an array component. Never a
 * production type or a test suite.
 */
@ArchitectureFixture("illegal: foreign repository as an array component")
public final class ForeignRepositoryArrayFixture {
  @SuppressWarnings("unused")
  private RepositoryJdbcRepository[] repositories;
}

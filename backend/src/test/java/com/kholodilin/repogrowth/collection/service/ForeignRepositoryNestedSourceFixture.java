package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;

/**
 * Intentionally illegal ArchUnit fixture: foreign repository held by a nested type. Never a
 * production type or a test suite.
 */
@ArchitectureFixture("illegal: foreign repository held by a nested type")
public final class ForeignRepositoryNestedSourceFixture {
  public static final class Holder {
    @SuppressWarnings("unused")
    private RepositoryJdbcRepository repository;
  }
}

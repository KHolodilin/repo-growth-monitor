package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;

/**
 * Intentionally illegal ArchUnit fixture: foreign repository only as a method return type. Never a
 * production type or a test suite.
 */
@ArchitectureFixture("illegal: foreign repository only as a method return type")
public final class ForeignRepositoryReturnTypeFixture {
  static RepositoryJdbcRepository none() {
    return null;
  }
}

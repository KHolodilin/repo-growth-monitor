package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;

/**
 * Intentionally illegal ArchUnit fixture: foreign repository referenced only as a class literal.
 * Never a production type or a test suite.
 */
@ArchitectureFixture("illegal: foreign repository referenced only as a class literal")
public final class ForeignRepositoryClassLiteralFixture {
  static String beanType() {
    return RepositoryJdbcRepository.class.getName();
  }
}

package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import java.util.function.Supplier;

/**
 * Intentionally illegal ArchUnit fixture: foreign repository only as a Supplier type argument.
 * Never a production type or a test suite.
 */
@ArchitectureFixture("illegal: foreign repository only as a Supplier type argument")
public final class ForeignRepositorySupplierFixture {
  @SuppressWarnings("unused")
  private Supplier<RepositoryJdbcRepository> repository;
}

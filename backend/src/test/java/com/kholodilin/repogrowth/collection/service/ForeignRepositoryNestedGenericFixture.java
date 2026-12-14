package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Intentionally illegal ArchUnit fixture: foreign repository nested inside generic type arguments.
 * Never a production type or a test suite.
 */
@ArchitectureFixture("illegal: foreign repository nested inside generic type arguments")
public final class ForeignRepositoryNestedGenericFixture {
  @SuppressWarnings("unused")
  private Map<String, List<Optional<RepositoryJdbcRepository>>> repositories;
}

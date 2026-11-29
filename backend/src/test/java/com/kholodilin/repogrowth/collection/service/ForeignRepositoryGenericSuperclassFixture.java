package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Intentionally illegal ArchUnit fixture: extending a class parameterized with a foreign
 * repository. Never a production type or a test suite.
 */
@ArchitectureFixture("illegal: extending a class parameterized with a foreign repository")
public final class ForeignRepositoryGenericSuperclassFixture
    extends AtomicReference<RepositoryJdbcRepository> {
  private static final long serialVersionUID = 1L;
}

package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import java.util.function.Supplier;

/**
 * Intentionally illegal ArchUnit fixture: implementing an interface that exposes a foreign
 * repository. Never a production type or a test suite.
 */
@ArchitectureFixture("illegal: implementing an interface that exposes a foreign repository")
public abstract class ForeignRepositorySupertypeFixture
    implements Supplier<RepositoryJdbcRepository> {}

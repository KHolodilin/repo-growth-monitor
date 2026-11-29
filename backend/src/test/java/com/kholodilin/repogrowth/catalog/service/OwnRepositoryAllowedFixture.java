package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Legal ArchUnit fixture: a catalog service using only its own catalog repository. Never a
 * production type or a test suite.
 */
@ArchitectureFixture("legal: a catalog service using only its own catalog repository")
public final class OwnRepositoryAllowedFixture implements Supplier<RepositoryJdbcRepository> {
  @SuppressWarnings("unused")
  private RepositoryJdbcRepository repository;

  @SuppressWarnings("unused")
  private List<Supplier<RepositoryJdbcRepository>> repositories;

  static RepositoryJdbcRepository create(JdbcClient client) {
    return new RepositoryJdbcRepository(client);
  }

  @Override
  public RepositoryJdbcRepository get() {
    return repository;
  }
}

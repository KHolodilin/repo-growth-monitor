package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Intentionally illegal ArchUnit fixture: foreign repository constructed only inside a method body.
 * Never a production type or a test suite.
 */
@ArchitectureFixture("illegal: foreign repository constructed only inside a method body")
public final class ForeignRepositoryConstructionFixture {
  static Object create(JdbcClient client) {
    return new RepositoryJdbcRepository(client);
  }
}

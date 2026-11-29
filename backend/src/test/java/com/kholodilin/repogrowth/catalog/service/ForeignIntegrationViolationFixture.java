package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.collection.integration.CollectorNodeClient;

/**
 * Intentionally illegal ArchUnit fixture: catalog depending on a collection integration adapter.
 * Never a production type or a test suite.
 */
@ArchitectureFixture("illegal: catalog depending on a collection integration adapter")
public final class ForeignIntegrationViolationFixture {
  @SuppressWarnings("unused")
  private CollectorNodeClient client;
}

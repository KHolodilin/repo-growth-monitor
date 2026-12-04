package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.collection.controller.SystemStatusController;

/**
 * Intentionally illegal ArchUnit fixture: catalog depending on a collection controller. Never a
 * production type or a test suite.
 */
@ArchitectureFixture("illegal: catalog depending on a collection controller")
public final class ForeignControllerViolationFixture {
  @SuppressWarnings("unused")
  private SystemStatusController controller;
}

package com.kholodilin.repogrowth.architecture.fixtures.support;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.architecture.fixtures.ComposedTestAnnotationFixture;

/**
 * Intentionally illegal fixture: a suite using a composed @Test annotation in a support-shaped
 * package. Its name keeps it out of Surefire; only the support-suite ArchUnit effectiveness check
 * imports it.
 */
@ArchitectureFixture("illegal: a suite using a composed @Test annotation in support")
class SupportComposedSuiteFixture {
  @ComposedTestAnnotationFixture
  void composedCheck() {}
}

package com.kholodilin.repogrowth.architecture.fixtures.support;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import org.junit.jupiter.api.RepeatedTest;

/**
 * Intentionally illegal fixture: a @RepeatedTest suite in a support-shaped package. Its name keeps
 * it out of Surefire; only the support-suite ArchUnit effectiveness check imports it.
 */
@ArchitectureFixture("illegal: a @RepeatedTest suite in support")
class SupportRepeatedSuiteFixture {
  @RepeatedTest(1)
  void repeatedCheck() {}
}

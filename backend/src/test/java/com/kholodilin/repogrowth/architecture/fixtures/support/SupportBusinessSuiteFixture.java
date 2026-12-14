package com.kholodilin.repogrowth.architecture.fixtures.support;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import org.junit.jupiter.api.Test;

/**
 * Intentionally illegal fixture: a business @Test suite without IT suffix in a support-shaped
 * package. Its name keeps it out of Surefire; only the support-suite ArchUnit effectiveness check
 * imports it.
 */
@ArchitectureFixture("illegal: a business @Test suite without IT suffix in support")
class SupportBusinessSuiteFixture {
  @Test
  void businessCheck() {}
}

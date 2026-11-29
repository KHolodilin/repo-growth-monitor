package com.kholodilin.archfixtures.collector.support;

import org.junit.jupiter.api.Test;

/**
 * Intentionally illegal ArchUnit fixture: an executable suite in a support-shaped package. Lives
 * outside {@code com.kholodilin.collector} so only the effectiveness check imports it.
 */
class MisplacedSuiteFixture {
  @Test
  void businessCheck() {}
}

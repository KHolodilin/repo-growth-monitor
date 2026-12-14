package com.kholodilin.archfixtures.collector.architecture;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Intentionally illegal ArchUnit fixture: a parameterized suite hidden among architecture helpers.
 * Lives outside {@code com.kholodilin.collector} so only the effectiveness check imports it.
 */
class MisplacedParameterizedSuiteFixture {
  @ParameterizedTest
  @ValueSource(ints = 1)
  void parameterizedCheck(int value) {}
}

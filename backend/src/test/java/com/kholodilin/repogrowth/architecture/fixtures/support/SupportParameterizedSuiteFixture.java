package com.kholodilin.repogrowth.architecture.fixtures.support;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Intentionally illegal fixture: a @ParameterizedTest suite in a support-shaped package. Its name
 * keeps it out of Surefire; only the support-suite ArchUnit effectiveness check imports it.
 */
@ArchitectureFixture("illegal: a @ParameterizedTest suite in support")
class SupportParameterizedSuiteFixture {
  @ParameterizedTest
  @ValueSource(ints = 1)
  void parameterizedCheck(int value) {}
}

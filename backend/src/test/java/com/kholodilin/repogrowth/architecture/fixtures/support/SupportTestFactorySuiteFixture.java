package com.kholodilin.repogrowth.architecture.fixtures.support;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Intentionally illegal fixture: a @TestFactory suite in a support-shaped package. Its name keeps
 * it out of Surefire; only the support-suite ArchUnit effectiveness check imports it.
 */
@ArchitectureFixture("illegal: a @TestFactory suite in support")
class SupportTestFactorySuiteFixture {
  @TestFactory
  Stream<DynamicTest> dynamicChecks() {
    return Stream.empty();
  }
}

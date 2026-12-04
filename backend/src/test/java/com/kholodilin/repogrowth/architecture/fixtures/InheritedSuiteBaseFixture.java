package com.kholodilin.repogrowth.architecture.fixtures;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import org.junit.jupiter.api.Test;

/**
 * Abstract base outside the analyzed support fixture package whose {@code @Test} is inherited by
 * {@code SupportInheritedSuiteFixture}. Never a Surefire suite.
 */
@ArchitectureFixture("inherited executable test base")
public abstract class InheritedSuiteBaseFixture {
  @Test
  void inheritedBusinessCheck() {}
}

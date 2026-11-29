package com.kholodilin.repogrowth.architecture.fixtures.support;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import com.kholodilin.repogrowth.architecture.fixtures.InheritedSuiteBaseFixture;

/**
 * Intentionally illegal fixture: a concrete suite inheriting @Test methods in a support-shaped
 * package. Its name keeps it out of Surefire; only the support-suite ArchUnit effectiveness check
 * imports it.
 */
@ArchitectureFixture("illegal: a concrete suite inheriting @Test methods in support")
class SupportInheritedSuiteFixture extends InheritedSuiteBaseFixture {}

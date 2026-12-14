package com.kholodilin.repogrowth.catalog.weird;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;

/**
 * Intentionally illegal ArchUnit fixture: a known module class outside any agreed layer. Never a
 * production type or a test suite.
 */
@ArchitectureFixture("illegal: a known module class outside any agreed layer")
public final class BadLayerFixture {}

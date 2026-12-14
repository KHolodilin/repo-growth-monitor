package com.kholodilin.repogrowth.unknownmod.service;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;

/**
 * Intentionally illegal ArchUnit fixture: a class in an unknown top-level module. Never a
 * production type or a test suite.
 */
@ArchitectureFixture("illegal: a class in an unknown top-level module")
public final class UnknownModuleFixture {}

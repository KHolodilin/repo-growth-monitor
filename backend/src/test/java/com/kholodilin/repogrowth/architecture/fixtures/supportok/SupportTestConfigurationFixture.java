package com.kholodilin.repogrowth.architecture.fixtures.supportok;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import org.springframework.boot.test.context.TestConfiguration;

/** Legal support-shaped fixture: a {@code @TestConfiguration} without tests. */
@ArchitectureFixture("legal: TestConfiguration in support")
@TestConfiguration(proxyBeanMethods = false)
public class SupportTestConfigurationFixture {}

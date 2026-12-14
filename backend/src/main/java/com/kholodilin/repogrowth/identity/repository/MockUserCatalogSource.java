package com.kholodilin.repogrowth.identity.repository;

import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import java.util.Map;

/** Read contract for mock login definitions consumed by {@code MockUserCatalog}. */
public interface MockUserCatalogSource {
  /** Mock login definitions keyed by username; empty when the mock-only store is undefined. */
  Map<String, MockUserDefinition> loadCatalog();
}

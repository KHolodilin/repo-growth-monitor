package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LegacyCollectionRunFinalizerTest {
  @Test
  void mapsLegacyCollectTaskTypesOnly() {
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("STATS")).isEqualTo("REPOSITORY_STATS");
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("TRAFFIC")).isEqualTo("TRAFFIC");
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("REFERRERS")).isEqualTo("REFERRERS");
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("POPULAR_PATHS"))
        .isEqualTo("POPULAR_PATHS");
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("GROWTH_EVENTS"))
        .isEqualTo("GROWTH_EVENTS");
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("LANGUAGES")).isEqualTo("LANGUAGES");
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("DISCOVER_REPOSITORIES")).isNull();
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("SEARCH_QUERY")).isNull();
    assertThat(LegacyCollectionRunFinalizer.legacyJobType(null)).isNull();
  }
}

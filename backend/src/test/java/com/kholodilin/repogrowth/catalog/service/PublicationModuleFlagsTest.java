package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.repogrowth.catalog.util.PublicationModuleFlags;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PublicationModuleFlagsTest {
  @Test
  void mapsEveryModuleOntoPublicationFlag() {
    assertThat(PublicationModuleFlags.column(PublicationAccess.Module.DASHBOARD))
        .isEqualTo("public_dashboard_enabled");
    assertThat(PublicationModuleFlags.column(PublicationAccess.Module.TRAFFIC))
        .isEqualTo("public_traffic_enabled");
    assertThat(PublicationModuleFlags.column(PublicationAccess.Module.STATS))
        .isEqualTo("public_stats_enabled");
    assertThat(PublicationModuleFlags.column(PublicationAccess.Module.SEARCH))
        .isEqualTo("public_search_enabled");
    assertThat(PublicationModuleFlags.column(PublicationAccess.Module.TOPICS))
        .isEqualTo("public_topics_enabled");
    assertThat(PublicationModuleFlags.column(PublicationAccess.Module.GROWTH_EVENTS))
        .isEqualTo("public_growth_events_enabled");
  }
}

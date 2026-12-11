package com.kholodilin.repogrowth.catalog.util;

import com.kholodilin.repogrowth.catalog.service.PublicationAccess;

/** Maps publication modules onto the repository publication flag columns. */
public final class PublicationModuleFlags {
  private PublicationModuleFlags() {}

  public static String column(PublicationAccess.Module module) {
    return switch (module) {
      case DASHBOARD -> "public_dashboard_enabled";
      case TRAFFIC -> "public_traffic_enabled";
      case STATS -> "public_stats_enabled";
      case SEARCH -> "public_search_enabled";
      case TOPICS -> "public_topics_enabled";
      case GROWTH_EVENTS -> "public_growth_events_enabled";
    };
  }
}

package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import java.util.List;

/** Builds {@link RepositoryBadgeConfig} from admin request fields. */
public final class RepositoryBadgeConfigBuilder {
  private RepositoryBadgeConfigBuilder() {}

  public static RepositoryBadgeConfig create(
      String format,
      List<String> metrics,
      Boolean showChange,
      Boolean showMiniCharts,
      Boolean showOwner) {
    return new RepositoryBadgeConfig(
        BadgeConfigParsing.format(format),
        BadgeConfigParsing.metrics(metrics),
        showChange == null || showChange,
        showMiniCharts == null || showMiniCharts,
        showOwner == null || showOwner);
  }
}

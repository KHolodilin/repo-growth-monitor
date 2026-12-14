package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import java.util.List;

/** Builds {@link ProfileBadgeConfig} from admin request fields. */
public final class ProfileBadgeConfigBuilder {
  private ProfileBadgeConfigBuilder() {}

  public static ProfileBadgeConfig create(
      String format,
      List<String> metrics,
      Boolean showChange,
      Boolean showMiniCharts,
      Boolean includeProfileViews,
      Boolean showOwner) {
    return new ProfileBadgeConfig(
        BadgeConfigParsing.format(format),
        BadgeConfigParsing.metrics(metrics),
        showChange == null || showChange,
        showMiniCharts == null || showMiniCharts,
        Boolean.TRUE.equals(includeProfileViews),
        showOwner == null || showOwner);
  }
}

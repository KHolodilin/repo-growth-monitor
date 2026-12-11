package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import java.util.List;
import java.util.Locale;

/** Builds {@link TopRepositoriesConfig} from admin request fields. */
public final class TopRepositoriesConfigBuilder {
  private TopRepositoriesConfigBuilder() {}

  public static TopRepositoriesConfig create(
      Integer topCount,
      String selectionMode,
      String rankBy,
      List<Long> repositoryIds,
      Boolean showDescription,
      Boolean showLanguage,
      Boolean showMiniCharts,
      Boolean excludeArchived,
      Boolean excludeForks,
      Boolean showOwner,
      Boolean showPortfolioTotal,
      Boolean showComparisonBars) {
    TopRepositoriesConfig.SelectionMode mode =
        selectionMode == null
            ? TopRepositoriesConfig.SelectionMode.AUTOMATIC
            : TopRepositoriesConfig.SelectionMode.valueOf(selectionMode.toUpperCase(Locale.ROOT));
    return new TopRepositoriesConfig(
        topCount == null ? TopRepositoriesConfig.DEFAULT_COUNT : topCount,
        mode,
        rankBy == null ? BadgeMetric.STARS : BadgeMetric.parse(rankBy),
        repositoryIds == null ? List.of() : repositoryIds,
        showDescription == null || showDescription,
        showLanguage == null || showLanguage,
        showMiniCharts == null || showMiniCharts,
        excludeArchived == null || excludeArchived,
        excludeForks == null || excludeForks,
        showOwner == null || showOwner,
        showPortfolioTotal == null || showPortfolioTotal,
        showComparisonBars == null || showComparisonBars);
  }
}

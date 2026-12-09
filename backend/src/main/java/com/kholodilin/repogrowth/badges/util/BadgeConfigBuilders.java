package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Typed badge config constructors shared by {@link BadgeConfigFactory}. */
public final class BadgeConfigBuilders {
  private BadgeConfigBuilders() {}

  public static ProfileBadgeConfig profile(
      String format,
      List<String> metrics,
      Boolean showChange,
      Boolean showMiniCharts,
      Boolean includeProfileViews,
      Boolean showOwner) {
    return new ProfileBadgeConfig(
        parseFormat(format),
        parseMetrics(metrics),
        showChange == null || showChange,
        showMiniCharts == null || showMiniCharts,
        Boolean.TRUE.equals(includeProfileViews),
        showOwner == null || showOwner);
  }

  public static RepositoryBadgeConfig repository(
      String format,
      List<String> metrics,
      Boolean showChange,
      Boolean showMiniCharts,
      Boolean showOwner) {
    return new RepositoryBadgeConfig(
        parseFormat(format),
        parseMetrics(metrics),
        showChange == null || showChange,
        showMiniCharts == null || showMiniCharts,
        showOwner == null || showOwner);
  }

  public static PortfolioGrowthConfig portfolio(
      String portfolioMode, Boolean showOwner, List<String> metrics) {
    PortfolioGrowthConfig.Mode mode =
        portfolioMode == null
            ? PortfolioGrowthConfig.Mode.TOTAL_STARS
            : PortfolioGrowthConfig.Mode.valueOf(portfolioMode.toUpperCase(Locale.ROOT));
    return new PortfolioGrowthConfig(
        mode, showOwner == null || showOwner, firstMetricOr(metrics, BadgeMetric.STARS));
  }

  public static TopRepositoriesConfig top(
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

  public static ViewCounterConfig viewCounter(String viewCounterLabel) {
    return new ViewCounterConfig(viewCounterLabel);
  }

  private static BadgeFormat parseFormat(String format) {
    return format == null || format.isBlank() ? BadgeFormat.DEFAULT : BadgeFormat.parse(format);
  }

  private static List<BadgeMetric> parseMetrics(List<String> metrics) {
    if (metrics == null) {
      return List.of();
    }
    List<BadgeMetric> out = new ArrayList<>();
    for (String metric : metrics) {
      out.add(BadgeMetric.parse(metric));
    }
    return out;
  }

  private static BadgeMetric firstMetricOr(List<String> metrics, BadgeMetric fallback) {
    if (metrics == null || metrics.isEmpty()) {
      return fallback;
    }
    return BadgeMetric.parse(metrics.getFirst());
  }
}

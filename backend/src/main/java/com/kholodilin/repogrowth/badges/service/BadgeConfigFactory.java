package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;

/** Builds typed {@link BadgeConfig} from admin request fields. */
@Service
public class BadgeConfigFactory {

  public BadgeConfig create(
      BadgeType type,
      String format,
      List<String> metrics,
      Boolean showChange,
      Boolean showMiniCharts,
      Boolean includeProfileViews,
      Boolean showOwner,
      String portfolioMode,
      Integer topCount,
      String selectionMode,
      String rankBy,
      List<Long> repositoryIds,
      Boolean showDescription,
      Boolean showLanguage,
      Boolean showPortfolioTotal,
      Boolean showComparisonBars,
      Boolean excludeArchived,
      Boolean excludeForks,
      String viewCounterLabel) {
    try {
      return switch (type) {
        case PROFILE ->
            new ProfileBadgeConfig(
                parseFormat(format),
                parseMetrics(metrics),
                showChange == null || showChange,
                showMiniCharts == null || showMiniCharts,
                Boolean.TRUE.equals(includeProfileViews),
                showOwner == null || showOwner);
        case REPOSITORY ->
            new RepositoryBadgeConfig(
                parseFormat(format),
                parseMetrics(metrics),
                showChange == null || showChange,
                showMiniCharts == null || showMiniCharts,
                showOwner == null || showOwner);
        case PORTFOLIO_GROWTH ->
            new PortfolioGrowthConfig(
                portfolioMode == null
                    ? PortfolioGrowthConfig.Mode.TOTAL_STARS
                    : PortfolioGrowthConfig.Mode.valueOf(portfolioMode.toUpperCase(Locale.ROOT)),
                showOwner == null || showOwner,
                firstMetricOr(metrics, BadgeMetric.STARS));
        case TOP_REPOSITORIES ->
            new TopRepositoriesConfig(
                topCount == null ? TopRepositoriesConfig.DEFAULT_COUNT : topCount,
                selectionMode == null
                    ? TopRepositoriesConfig.SelectionMode.AUTOMATIC
                    : TopRepositoriesConfig.SelectionMode.valueOf(
                        selectionMode.toUpperCase(Locale.ROOT)),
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
        case VIEW_COUNTER -> new ViewCounterConfig(viewCounterLabel);
      };
    } catch (IllegalArgumentException ex) {
      throw ApiException.validation(ex.getMessage());
    }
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

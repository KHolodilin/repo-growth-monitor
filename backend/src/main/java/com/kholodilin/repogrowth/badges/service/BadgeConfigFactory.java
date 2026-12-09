package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.List;
import org.springframework.stereotype.Service;
import com.kholodilin.repogrowth.badges.util.BadgeConfigBuilders;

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
            BadgeConfigBuilders.profile(
                format, metrics, showChange, showMiniCharts, includeProfileViews, showOwner);
        case REPOSITORY ->
            BadgeConfigBuilders.repository(format, metrics, showChange, showMiniCharts, showOwner);
        case PORTFOLIO_GROWTH -> BadgeConfigBuilders.portfolio(portfolioMode, showOwner, metrics);
        case TOP_REPOSITORIES ->
            BadgeConfigBuilders.top(
                topCount,
                selectionMode,
                rankBy,
                repositoryIds,
                showDescription,
                showLanguage,
                showMiniCharts,
                excludeArchived,
                excludeForks,
                showOwner,
                showPortfolioTotal,
                showComparisonBars);
        case VIEW_COUNTER -> BadgeConfigBuilders.viewCounter(viewCounterLabel);
      };
    } catch (IllegalArgumentException ex) {
      throw ApiException.validation(ex.getMessage());
    }
  }
}

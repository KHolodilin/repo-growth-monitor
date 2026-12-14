package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Dispatches admin request fields to the type-specific badge config builder.
 *
 * <p>One Spring factory collaborator ({@code @Component}); each badge type owns its builder.
 */
@Component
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
            ProfileBadgeConfigBuilder.create(
                format, metrics, showChange, showMiniCharts, includeProfileViews, showOwner);
        case REPOSITORY ->
            RepositoryBadgeConfigBuilder.create(
                format, metrics, showChange, showMiniCharts, showOwner);
        case PORTFOLIO_GROWTH ->
            PortfolioGrowthConfigBuilder.create(portfolioMode, showOwner, metrics);
        case TOP_REPOSITORIES ->
            TopRepositoriesConfigBuilder.create(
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
        case VIEW_COUNTER -> ViewCounterConfigBuilder.create(viewCounterLabel);
        case MOST_USED_LANGUAGES -> MostUsedLanguagesConfigBuilder.create(topCount, showOwner);
      };
    } catch (IllegalArgumentException ex) {
      throw ApiException.validation(ex.getMessage());
    }
  }
}

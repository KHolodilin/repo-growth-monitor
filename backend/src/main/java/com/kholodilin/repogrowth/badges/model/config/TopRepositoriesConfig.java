package com.kholodilin.repogrowth.badges.model.config;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import java.util.List;

public record TopRepositoriesConfig(
    int count,
    SelectionMode selectionMode,
    BadgeMetric rankBy,
    List<Long> repositoryIds,
    boolean showDescription,
    boolean showLanguage,
    boolean showMiniCharts,
    boolean excludeArchived,
    boolean excludeForks,
    boolean showOwner,
    boolean showPortfolioTotal,
    boolean showComparisonBars)
    implements BadgeConfig {

  public enum SelectionMode {
    AUTOMATIC,
    MANUAL
  }

  public static final int DEFAULT_COUNT = 3;

  public TopRepositoriesConfig {
    if (count <= 0) {
      count = DEFAULT_COUNT;
    }
    if (selectionMode == null) {
      selectionMode = SelectionMode.AUTOMATIC;
    }
    if (rankBy == null) {
      rankBy = BadgeMetric.STARS;
    }
    repositoryIds = repositoryIds == null ? List.of() : List.copyOf(repositoryIds);
  }

  @Override
  public BadgeType type() {
    return BadgeType.TOP_REPOSITORIES;
  }

  public static TopRepositoriesConfig defaults() {
    return new TopRepositoriesConfig(
        DEFAULT_COUNT,
        SelectionMode.AUTOMATIC,
        BadgeMetric.STARS,
        List.of(),
        true,
        true,
        true,
        true,
        true,
        true,
        true,
        true);
  }
}

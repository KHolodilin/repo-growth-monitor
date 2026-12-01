package com.kholodilin.repogrowth.badges.model.render;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import java.util.List;

public record TopRepositoriesModel(
    BadgeTheme theme,
    String title,
    String periodWire,
    String periodLabel,
    String ownerLogin,
    boolean showOwner,
    boolean showPortfolioTotal,
    boolean showComparisonBars,
    boolean manualSelection,
    String rankingMetricLabel,
    Long portfolioTotal,
    int scopeCount,
    String dataDate,
    String brandHref,
    boolean showDescription,
    boolean showLanguage,
    boolean showMiniCharts,
    List<TopRepoItem> items)
    implements BadgeRenderModel {

  public TopRepositoriesModel {
    items = items == null ? List.of() : List.copyOf(items);
    if (ownerLogin == null) {
      ownerLogin = "";
    }
    if (periodLabel == null) {
      periodLabel = "";
    }
    if (rankingMetricLabel == null) {
      rankingMetricLabel = "";
    }
    if (dataDate == null) {
      dataDate = "";
    }
    if (brandHref == null) {
      brandHref = "";
    }
  }
}

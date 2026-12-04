package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import java.util.List;

public final class TopRepositoriesModelSamples {
  private TopRepositoriesModelSamples() {}

  public static TopRepositoriesModel sample(
      BadgeTheme theme,
      String title,
      String periodWire,
      String ownerLogin,
      boolean showDescription,
      boolean showLanguage,
      boolean showMiniCharts,
      List<TopRepoItem> items) {
    return new TopRepositoriesModel(
        theme,
        title,
        periodWire,
        "Last 30 days",
        ownerLogin,
        true,
        true,
        true,
        false,
        "Stars",
        items.stream().mapToLong(TopRepoItem::stars).sum() > 0
            ? items.stream().mapToLong(TopRepoItem::stars).sum()
            : null,
        Math.max(3, items.size()),
        "30 Nov 2026",
        "http://localhost:8082/" + ownerLogin,
        showDescription,
        showLanguage,
        showMiniCharts,
        items);
  }
}

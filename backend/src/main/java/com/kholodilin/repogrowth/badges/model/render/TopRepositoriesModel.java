package com.kholodilin.repogrowth.badges.model.render;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import java.util.List;

public record TopRepositoriesModel(
    BadgeTheme theme,
    String title,
    String periodWire,
    String ownerLogin,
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
  }
}

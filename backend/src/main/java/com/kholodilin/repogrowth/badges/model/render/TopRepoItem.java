package com.kholodilin.repogrowth.badges.model.render;

import java.util.List;

public record TopRepoItem(
    long repositoryId,
    String name,
    String description,
    String language,
    String languageColor,
    long stars,
    long forks,
    Long selectedMetricValue,
    String selectedMetricLabel,
    List<ChartPoint> sparkline) {

  public TopRepoItem {
    sparkline = sparkline == null ? List.of() : List.copyOf(sparkline);
    if (description == null) {
      description = "";
    }
    if (language == null) {
      language = "";
    }
    if (languageColor == null) {
      languageColor = "#8b949e";
    }
  }
}

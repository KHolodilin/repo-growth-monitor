package com.kholodilin.repogrowth.common.model;

/** Plain rank-sort settings frozen into SEARCH_QUERY / TOPIC_WATCH assignment parameters. */
public record CollectorSearchSettings(String rankSort, String rankSortOrder) {
  /** Null sort/order means GitHub Best Match (omit sort query params). */
  public String githubSort() {
    return "best_match".equals(rankSort) ? null : rankSort;
  }

  public String githubOrder() {
    return githubSort() == null ? null : rankSortOrder;
  }

  public String sortModeLabel() {
    return rankSort;
  }
}

package com.kholodilin.collector.model.github;

import java.util.List;

/** One page of contributor observations. */
public record ContributorPage(List<ContributorEntry> items, boolean hasNext) {
  public ContributorPage {
    items = items == null ? List.of() : List.copyOf(items);
  }

  public record ContributorEntry(String login, String type) {}
}

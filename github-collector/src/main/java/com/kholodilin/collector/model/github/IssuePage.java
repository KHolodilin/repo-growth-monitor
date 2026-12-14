package com.kholodilin.collector.model.github;

import java.util.List;

public record IssuePage(List<IssueObservation> items, boolean hasNext) {
  public IssuePage {
    items = items == null ? List.of() : List.copyOf(items);
  }

  public int size() {
    return items.size();
  }
}

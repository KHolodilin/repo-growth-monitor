package com.kholodilin.collector.model.github;

import java.util.List;

public record ReleasePage(List<ReleaseObservation> items, boolean hasNext) {
  public ReleasePage {
    items = items == null ? List.of() : List.copyOf(items);
  }

  public int size() {
    return items.size();
  }
}

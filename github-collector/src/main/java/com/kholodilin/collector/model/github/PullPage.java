package com.kholodilin.collector.model.github;

import java.util.List;

public record PullPage(List<PullObservation> items, boolean hasNext) {
  public PullPage {
    items = items == null ? List.of() : List.copyOf(items);
  }

  public int size() {
    return items.size();
  }
}

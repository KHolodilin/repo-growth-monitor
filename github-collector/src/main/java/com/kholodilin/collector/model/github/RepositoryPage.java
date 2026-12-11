package com.kholodilin.collector.model.github;

import java.util.List;

public record RepositoryPage(List<RepositoryObservation> items, boolean hasNext) {
  public RepositoryPage {
    items = items == null ? List.of() : List.copyOf(items);
  }

  public int size() {
    return items.size();
  }
}

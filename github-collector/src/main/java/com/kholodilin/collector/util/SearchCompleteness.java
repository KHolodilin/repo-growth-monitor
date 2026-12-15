package com.kholodilin.collector.util;

import com.kholodilin.collector.model.github.SearchObservation;
import java.util.Objects;

/**
 * Search/topic completeness before recording absence (TZ §7.3 / U26). Incomplete or truncated
 * pages must not become a false "not in top" result.
 */
public final class SearchCompleteness {
  private SearchCompleteness() {}

  public static boolean isCompletePage(SearchObservation data, int resultLimit) {
    Objects.requireNonNull(data, "data");
    if (resultLimit < 1) {
      throw new IllegalArgumentException("resultLimit must be >= 1");
    }
    if (data.incompleteResults()) {
      return false;
    }
    int expected = (int) Math.min(resultLimit, data.totalCount());
    return data.items().size() >= expected;
  }

  public static boolean mayRecordAbsence(SearchObservation data, int resultLimit) {
    return isCompletePage(data, resultLimit);
  }
}

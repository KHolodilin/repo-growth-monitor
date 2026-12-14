package com.kholodilin.repogrowth.catalog.util;

import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.Map;
import java.util.Set;

/** Validates and resolves owner-directory sort/order/offset parameters. */
public final class OwnerDirectorySort {
  private static final Map<String, String> COLUMNS =
      Map.of(
          "owner",
          "login",
          "repositories",
          "repositories",
          "stars",
          "stars",
          "forks",
          "forks",
          "watchers",
          "watchers",
          "contributors",
          "contributors");

  private OwnerDirectorySort() {}

  public static String column(String sort, String order, long offset) {
    String column = COLUMNS.get(sort);
    if (column == null || !Set.of("asc", "desc").contains(order) || offset < 0 || offset > 10000) {
      throw ApiException.validation("Invalid directory pagination or sort");
    }
    return column;
  }

  public static int pageSize(int size) {
    if (size < 1 || size > 100) {
      throw ApiException.validation("limit must be 1..100");
    }
    return size;
  }
}

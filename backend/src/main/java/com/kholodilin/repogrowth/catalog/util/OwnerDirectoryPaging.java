package com.kholodilin.repogrowth.catalog.util;

import com.kholodilin.repogrowth.catalog.controller.OwnerDirectoryController.OwnerCard;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.page.CursorPage;
import java.util.ArrayList;
import java.util.List;

/** Cursor paging for the exact-login owner directory listing. */
public final class OwnerDirectoryPaging {
  private OwnerDirectoryPaging() {}

  public static long parseCursor(String cursor) {
    if (cursor == null || cursor.isBlank()) {
      return 0L;
    }
    try {
      long value = Long.parseLong(cursor.trim());
      if (value < 0) {
        throw ApiException.validation("Invalid cursor");
      }
      return value;
    } catch (NumberFormatException ex) {
      throw ApiException.validation("Invalid cursor");
    }
  }

  public static CursorPage<OwnerCard> page(List<OwnerCard> visible, String cursor, int limit) {
    int pageSize = Math.min(Math.max(limit, 1), 100);
    long afterId = parseCursor(cursor);
    List<OwnerCard> page = new ArrayList<>();
    String next = null;
    for (OwnerCard card : visible) {
      long id = Long.parseLong(card.ownerId());
      if (id <= afterId) {
        continue;
      }
      if (page.size() == pageSize) {
        next = card.ownerId();
        break;
      }
      page.add(card);
    }
    return CursorPage.of(page, next);
  }
}

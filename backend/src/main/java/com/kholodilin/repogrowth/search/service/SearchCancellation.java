package com.kholodilin.repogrowth.search.service;

/**
 * Cancels pending collection work for a deleted search query. Implemented by collection only when
 * orchestration is enabled, so search never depends on collection.
 */
public interface SearchCancellation {
  void cancelSearch(long queryId);
}

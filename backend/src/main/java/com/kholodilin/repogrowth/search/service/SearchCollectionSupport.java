package com.kholodilin.repogrowth.search.service;

import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.search.model.SearchQuery;
import com.kholodilin.repogrowth.search.repository.SearchQueryJdbcRepository;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Collection-facing search query reads without pulling {@link SearchQueryService} (and its catalog
 * dependency) into the collection orchestration cycle.
 */
@Service
public class SearchCollectionSupport {
  private final SearchQueryJdbcRepository queries;

  public SearchCollectionSupport(SearchQueryJdbcRepository queries) {
    this.queries = queries;
  }

  public List<SearchQuery> listByRepository(long repositoryId) {
    return queries.findByRepository(repositoryId);
  }

  public SearchQuery require(long id) {
    return queries.findById(id).orElseThrow(() -> ApiException.notFound("Search query not found"));
  }
}

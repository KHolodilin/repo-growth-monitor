package com.kholodilin.repogrowth.search.service;

import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.PriorTrackedRank;
import com.kholodilin.repogrowth.search.model.SearchQuery;
import com.kholodilin.repogrowth.search.repository.SearchQueryJdbcRepository;
import com.kholodilin.repogrowth.search.repository.SearchRunJdbcRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Collection-facing search query reads without pulling {@link SearchQueryService} (and its catalog
 * dependency) into the collection orchestration cycle.
 */
@RequiredArgsConstructor
@Service
public class SearchCollectionSupport {
  private final SearchQueryJdbcRepository queries;
  private final SearchRunJdbcRepository runs;

  public List<SearchQuery> listByRepository(long repositoryId) {
    return queries.findByRepository(repositoryId);
  }

  public SearchQuery require(long id) {
    return queries.findById(id).orElseThrow(() -> ApiException.notFound("Search query not found"));
  }

  /** Prior SUCCESS observation for B1 previous-in-top freeze. */
  public PriorTrackedRank priorSuccessfulRank(long searchQueryId, long repositoryId) {
    return runs.latestSuccessfulTrackedPosition(searchQueryId, repositoryId)
        .map(last -> PriorTrackedRank.of(last.position()))
        .orElseGet(PriorTrackedRank::none);
  }
}

package com.kholodilin.repogrowth.search.service;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.repogrowth.search.model.SearchResult;
import com.kholodilin.repogrowth.search.repository.SearchResultJdbcRepository;
import com.kholodilin.repogrowth.search.repository.SearchRunJdbcRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Search-owned persistence for SEARCH_QUERY collector snapshots. */
@Service
public class SearchRankApply {
  private final SearchRunJdbcRepository searchRuns;
  private final SearchResultJdbcRepository searchResults;
  private final RepositoryEnricher enricher;

  public SearchRankApply(
      SearchRunJdbcRepository searchRuns,
      SearchResultJdbcRepository searchResults,
      RepositoryEnricher enricher) {
    this.searchRuns = searchRuns;
    this.searchResults = searchResults;
    this.enricher = enricher;
  }

  @Transactional
  public long applySuccess(long targetId, long repositoryId, JobRequest job, Snapshot snapshot) {
    searchRuns.insertIgnore(targetId, repositoryId, job.businessDate());
    long run = searchRuns.find(targetId, job.businessDate()).orElseThrow().id();
    List<SearchResult> rows = new ArrayList<>();
    for (RankedRepository item : snapshot.rankings())
      rows.add(enricher.fromRanking(run, item.position(), item));
    searchResults.replaceAll(run, rows);
    String sort = job.parameters().sort();
    String sortMode = sort == null || sort.isBlank() ? "stars" : sort;
    searchRuns.markSuccess(
        run, Math.toIntExact(snapshot.totalResults()), snapshot.trackedPosition(), sortMode);
    boolean enriched = rows.stream().allMatch(row -> row.metadataUpdatedAt() != null);
    searchRuns.markEnrichment(run, enriched ? "SUCCESS" : "PARTIAL");
    boolean publicRows =
        job.parameters().publicOnly() && Boolean.TRUE.equals(snapshot.publicScopeVerified());
    searchRuns.updateSnapshotScope(run, snapshot.observedAt(), publicRows);
    return run;
  }

  @Transactional
  public void applyFailure(
      long targetId, long repositoryId, JobRequest job, String code, String message) {
    searchRuns.upsertFailed(targetId, repositoryId, job.businessDate(), code, message);
  }
}

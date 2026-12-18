package com.kholodilin.repogrowth.search.service;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.repogrowth.search.model.SearchResult;
import com.kholodilin.repogrowth.search.repository.SearchResultJdbcRepository;
import com.kholodilin.repogrowth.search.repository.SearchRunJdbcRepository;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Search-owned persistence for SEARCH_QUERY collector snapshots. */
@RequiredArgsConstructor
@Service
public class SearchRankApply {
  private final SearchRunJdbcRepository searchRuns;
  private final SearchResultJdbcRepository searchResults;
  private final RepositoryEnricher enricher;

  @Transactional
  public long applySuccess(long targetId, long repositoryId, JobRequest job, Snapshot snapshot) {
    searchRuns.insertIgnore(targetId, repositoryId, job.businessDate());
    long run = searchRuns.find(targetId, job.businessDate()).orElseThrow().id();
    List<RankedRepository> rankings = publishableRankings(job, snapshot);
    List<SearchResult> rows = new ArrayList<>();
    for (RankedRepository item : rankings)
      rows.add(enricher.fromRanking(run, item.position(), item));
    searchResults.replaceAll(run, rows);
    String sort = job.parameters().sort();
    String sortMode = sort == null || sort.isBlank() ? "stars" : sort;
    Integer tracked = trackedAfterFilter(snapshot, rankings);
    searchRuns.markSuccess(run, Math.toIntExact(snapshot.totalResults()), tracked, sortMode);
    boolean enriched = rows.stream().allMatch(row -> row.metadataUpdatedAt() != null);
    searchRuns.markEnrichment(run, enriched ? "SUCCESS" : "PARTIAL");
    searchRuns.updateSnapshotScope(
        run, snapshot.observedAt(), publicScope(job, snapshot, rankings));
    return run;
  }

  /** Public searches persist only hits whose visibility was verified. */
  static List<RankedRepository> publishableRankings(JobRequest job, Snapshot snapshot) {
    if (!job.parameters().publicOnly()) {
      return snapshot.rankings();
    }
    List<RankedRepository> verified = new ArrayList<>();
    for (RankedRepository item : snapshot.rankings()) {
      if (item.knownPublic()) {
        verified.add(item);
      }
    }
    return verified;
  }

  static boolean publicScope(JobRequest job, Snapshot snapshot, List<RankedRepository> published) {
    return job.parameters().publicOnly()
        && Boolean.TRUE.equals(snapshot.publicScopeVerified())
        && published.size() == snapshot.rankings().size();
  }

  private static Integer trackedAfterFilter(Snapshot snapshot, List<RankedRepository> published) {
    if (snapshot.trackedPosition() == null) {
      return null;
    }
    if (published.size() != snapshot.rankings().size()) {
      return null;
    }
    return snapshot.trackedPosition();
  }

  @Transactional
  public void applyFailure(
      long targetId, long repositoryId, JobRequest job, String code, String message) {
    searchRuns.upsertFailed(targetId, repositoryId, job.businessDate(), code, message);
  }
}

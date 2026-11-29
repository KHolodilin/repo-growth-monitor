package com.kholodilin.repogrowth.search.service;

import com.kholodilin.repogrowth.catalog.service.CompetitorCard;
import com.kholodilin.repogrowth.catalog.service.CompetitorCard.CompetitorPoint;
import com.kholodilin.repogrowth.catalog.service.CompetitorCardAssembler;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.search.repository.SearchResultJdbcRepository;
import com.kholodilin.repogrowth.search.repository.SearchRunJdbcRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class CompetitorCardService {

  private final SearchQueryService searchQueryService;
  private final SearchResultJdbcRepository resultRepository;
  private final SearchRunJdbcRepository runRepository;
  private final CompetitorCardAssembler assembler;

  public CompetitorCardService(
      SearchQueryService searchQueryService,
      SearchResultJdbcRepository resultRepository,
      SearchRunJdbcRepository runRepository,
      CompetitorCardAssembler assembler) {
    this.searchQueryService = searchQueryService;
    this.resultRepository = resultRepository;
    this.runRepository = runRepository;
    this.assembler = assembler;
  }

  public CompetitorCard card(long searchQueryId, long githubRepositoryId) {
    searchQueryService.getQuery(searchQueryId);
    Map<LocalDate, SearchResultJdbcRepository.SnapshotValue> hits = new LinkedHashMap<>();
    String snapshotName = null;
    for (SearchResultJdbcRepository.SnapshotValue row :
        resultRepository.findSnapshots(searchQueryId)) {
      if (row.githubRepositoryId() != githubRepositoryId) {
        continue;
      }
      hits.put(row.date(), row);
      snapshotName = row.fullName();
    }
    if (snapshotName == null) {
      throw ApiException.notFound("Repository was not found in this search");
    }
    List<CompetitorPoint> points = new ArrayList<>();
    for (LocalDate date : runRepository.snapshotDates(searchQueryId)) {
      SearchResultJdbcRepository.SnapshotValue hit = hits.get(date);
      points.add(
          hit == null
              ? new CompetitorPoint(date, null, null)
              : new CompetitorPoint(date, hit.stars(), hit.forks()));
    }
    return assembler.assemble(githubRepositoryId, snapshotName, points);
  }

  /**
   * @deprecated Prefer {@link CompetitorCardAssembler#assemble}.
   */
  public CompetitorCard assemble(
      long githubRepositoryId, String snapshotName, List<CompetitorPoint> points) {
    return assembler.assemble(githubRepositoryId, snapshotName, points);
  }
}

package com.kholodilin.repogrowth.portfolio.service;


import com.kholodilin.repogrowth.portfolio.util.PortfolioHighlightMath;
import com.kholodilin.repogrowth.common.model.period.DashboardPeriod;
import com.kholodilin.repogrowth.events.service.GrowthEventService;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.Highlights;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.RepositoryRow;
import com.kholodilin.repogrowth.portfolio.util.PortfolioHighlightMath.VisitorRow;
import com.kholodilin.repogrowth.search.service.SearchQueryService;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse;

@RequiredArgsConstructor
@Service
public class PortfolioHighlightsService {

  private final SearchQueryService searchQueries;
  private final GrowthEventService events;

  public Highlights build(DashboardPeriod period, List<RepositoryRow> rows) {
    var ranks = searchQueries.successfulPositions(period.to());
    return new Highlights(
        PortfolioHighlightMath.strongestRise(ranks, period.from()),
        PortfolioHighlightMath.worstDrop(ranks, period.from()),
        PortfolioHighlightMath.promotionEvents(events.promotionCounts(period.from(), period.to())),
        visitorGrowth(rows));
  }

  public Highlights build(
      DashboardPeriod period,
      List<RepositoryRow> rows,
      Set<Long> searchRepositoryIds,
      Set<Long> eventRepositoryIds) {
    var ranks =
        searchQueries.successfulPositions(period.to()).stream()
            .filter(rank -> searchRepositoryIds.contains(rank.repositoryId()))
            .toList();
    var promotionCounts =
        events.promotionCounts(period.from(), period.to()).stream()
            .filter(count -> eventRepositoryIds.contains(count.repositoryId()))
            .toList();
    return new Highlights(
        PortfolioHighlightMath.strongestRise(ranks, period.from()),
        PortfolioHighlightMath.worstDrop(ranks, period.from()),
        PortfolioHighlightMath.promotionEvents(promotionCounts),
        visitorGrowth(rows));
  }

  private static DashboardResponse.VisitorHighlight visitorGrowth(List<RepositoryRow> rows) {
    return PortfolioHighlightMath.strongestVisitorGrowth(
        rows.stream()
            .map(row ->
                new VisitorRow(row.id(), row.fullName(), row.visitors(), row.growthPercent()))
            .toList());
  }
}

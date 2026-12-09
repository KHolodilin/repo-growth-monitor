package com.kholodilin.repogrowth.portfolio.service;

import com.kholodilin.repogrowth.events.model.PromotionCount;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.EventHighlight;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.RankHighlight;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.VisitorHighlight;
import com.kholodilin.repogrowth.search.model.SuccessfulRank;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse;

public final class PortfolioHighlightMath {

  private PortfolioHighlightMath() {}

  public record VisitorRow(
      long repositoryId, String fullName, Long visitors, Double growthPercent) {}

  public static RankHighlight strongestRise(List<SuccessfulRank> points, LocalDate from) {
    return choose(points, from, true);
  }

  public static RankHighlight worstDrop(List<SuccessfulRank> points, LocalDate from) {
    return choose(points, from, false);
  }

  public static EventHighlight promotionEvents(List<PromotionCount> counts) {
    if (counts.isEmpty()) {
      return null;
    }
    int total = 0;
    PromotionCount lead = null;
    List<String> names = new ArrayList<>();
    for (PromotionCount count : counts) {
      total += count.count();
      names.add(count.fullName());
      if (lead == null
          || count.count() > lead.count()
          || (count.count() == lead.count() && count.fullName().compareTo(lead.fullName()) < 0)) {
        lead = count;
      }
    }
    names.sort(Comparator.naturalOrder());
    return new EventHighlight(total, lead.repositoryId(), lead.fullName(), List.copyOf(names));
  }

  public static VisitorHighlight strongestVisitorGrowth(List<VisitorRow> rows) {
    VisitorHighlight best = null;
    long bestVisitors = Long.MIN_VALUE;
    for (VisitorRow row : rows) {
      if (row.growthPercent() == null) {
        continue;
      }
      long visitors = row.visitors() == null ? 0 : row.visitors();
      boolean better =
          best == null
              || row.growthPercent() > best.growthPercent()
              || (row.growthPercent().equals(best.growthPercent()) && visitors > bestVisitors)
              || (row.growthPercent().equals(best.growthPercent())
                  && visitors == bestVisitors
                  && row.fullName().compareTo(best.fullName()) < 0);
      if (better) {
        best = new VisitorHighlight(row.repositoryId(), row.fullName(), row.growthPercent());
        bestVisitors = visitors;
      }
    }
    return best;
  }

  private static RankHighlight choose(List<SuccessfulRank> points, LocalDate from, boolean rise) {
    return PortfolioHighlightChooser.choose(points, from, rise);
  }
}

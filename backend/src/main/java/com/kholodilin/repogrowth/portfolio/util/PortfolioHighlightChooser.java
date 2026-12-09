package com.kholodilin.repogrowth.portfolio.util;

import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.RankHighlight;
import com.kholodilin.repogrowth.search.model.SuccessfulRank;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse;

/** Selects strongest rise / worst drop rank highlights. */
public final class PortfolioHighlightChooser {

  private PortfolioHighlightChooser() {}

  static RankHighlight choose(List<SuccessfulRank> points, LocalDate from, boolean rise) {
    Map<String, List<SuccessfulRank>> groups = group(points);
    RankHighlight chosen = null;
    int chosenDelta = 0;
    for (List<SuccessfulRank> group : groups.values()) {
      RankWindow window = window(group, from);
      if (window == null) {
        continue;
      }
      int delta = window.start().position() - window.end().position();
      if (rise && delta <= 0) {
        continue;
      }
      if (!rise && delta >= 0) {
        continue;
      }
      if (better(chosen, chosenDelta, window.end(), delta, rise)) {
        chosen =
            new RankHighlight(
                window.end().repositoryId(),
                window.end().fullName(),
                window.end().queryName(),
                window.start().position(),
                window.end().position());
        chosenDelta = delta;
      }
    }
    return chosen;
  }

  private static Map<String, List<SuccessfulRank>> group(List<SuccessfulRank> points) {
    Map<String, List<SuccessfulRank>> groups = new LinkedHashMap<>();
    for (SuccessfulRank point : points) {
      groups
          .computeIfAbsent(
              point.repositoryId() + "\0" + point.queryName(), key -> new ArrayList<>())
          .add(point);
    }
    return groups;
  }

  private static RankWindow window(List<SuccessfulRank> group, LocalDate from) {
    group.sort(Comparator.comparing(SuccessfulRank::date));
    SuccessfulRank baseline = null;
    SuccessfulRank firstInWindow = null;
    SuccessfulRank end = null;
    for (SuccessfulRank point : group) {
      if (point.date().isBefore(from)) {
        baseline = point;
        continue;
      }
      if (firstInWindow == null) {
        firstInWindow = point;
      }
      end = point;
    }
    if (end == null) {
      return null;
    }
    SuccessfulRank start = baseline != null ? baseline : firstInWindow;
    if (start.date().equals(end.date())) {
      return null;
    }
    return new RankWindow(start, end);
  }

  private static boolean better(
      RankHighlight chosen, int chosenDelta, SuccessfulRank end, int delta, boolean rise) {
    if (chosen == null) {
      return true;
    }
    if (rise && delta > chosenDelta) {
      return true;
    }
    if (!rise && delta < chosenDelta) {
      return true;
    }
    return delta == chosenDelta && prefer(end, chosen, rise);
  }

  private static boolean prefer(SuccessfulRank end, RankHighlight chosen, boolean rise) {
    if (rise && end.position() != chosen.toRank()) {
      return end.position() < chosen.toRank();
    }
    if (!rise && end.position() != chosen.toRank()) {
      return end.position() > chosen.toRank();
    }
    return end.queryName().compareTo(chosen.queryName()) < 0;
  }

  private record RankWindow(SuccessfulRank start, SuccessfulRank end) {}
}

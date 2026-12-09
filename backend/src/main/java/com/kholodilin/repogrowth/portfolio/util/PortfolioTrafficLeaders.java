package com.kholodilin.repogrowth.portfolio.util;

import com.kholodilin.repogrowth.portfolio.model.DashboardResponse.TrafficLeader;
import java.util.Comparator;
import java.util.List;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse;

/** Shared top-N traffic/stat leader ranking for portfolio series. */
public final class PortfolioTrafficLeaders {

  private PortfolioTrafficLeaders() {}

  public static List<TrafficLeader> rankTop3(List<TrafficLeader> shares) {
    shares.sort(
        Comparator.comparingLong(TrafficLeader::value)
            .reversed()
            .thenComparing(TrafficLeader::fullName));
    return List.copyOf(shares.subList(0, Math.min(3, shares.size())));
  }
}

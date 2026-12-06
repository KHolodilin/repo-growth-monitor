package com.kholodilin.repogrowth.portfolio.service;

import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.TrafficLeader;
import java.util.Comparator;
import java.util.List;

/** Shared top-N traffic/stat leader ranking for portfolio series. */
final class PortfolioTrafficLeaders {

  private PortfolioTrafficLeaders() {}

  static List<TrafficLeader> rankTop3(List<TrafficLeader> shares) {
    shares.sort(
        Comparator.comparingLong(TrafficLeader::value)
            .reversed()
            .thenComparing(TrafficLeader::fullName));
    return List.copyOf(shares.subList(0, Math.min(3, shares.size())));
  }
}

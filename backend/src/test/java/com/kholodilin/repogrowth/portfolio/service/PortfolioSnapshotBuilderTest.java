package com.kholodilin.repogrowth.portfolio.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.portfolio.service.PortfolioDashboardService.PortfolioSnapshot;
import com.kholodilin.repogrowth.portfolio.util.PortfolioSnapshotBuilder;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PortfolioSnapshotBuilderTest {

  @Test
  void aggregatesTrafficAndStatsAcrossTrackedRepositories() {
    Repository left = repository(1L, "pulse", "northstar/pulse", 10);
    Repository right = repository(2L, "beacon", "northstar/beacon", 20);
    Map<Long, TrafficTotals> totals =
        Map.of(1L, new TrafficTotals(100, 40, 10, 5), 2L, new TrafficTotals(50, 20, 4, 2));

    PortfolioSnapshot snapshot =
        PortfolioSnapshotBuilder.build(
            List.of(left, right), List.of(left, right), List.of(left, right), totals);

    assertThat(snapshot.repositories()).isEqualTo(2);
    assertThat(snapshot.views()).isEqualTo(150L);
    assertThat(snapshot.visitors()).isEqualTo(60L);
    assertThat(snapshot.clones()).isEqualTo(14L);
    assertThat(snapshot.uniqueCloners()).isEqualTo(7L);
    assertThat(snapshot.stars()).isEqualTo(30L);
    assertThat(snapshot.table()).hasSize(2);
  }

  @Test
  void returnsNullTrafficAggregatesWhenTrafficModuleEmpty() {
    Repository only = repository(1L, "pulse", "northstar/pulse", 10);

    PortfolioSnapshot snapshot =
        PortfolioSnapshotBuilder.build(List.of(only), List.of(), List.of(only), Map.of());

    assertThat(snapshot.views()).isNull();
    assertThat(snapshot.visitors()).isNull();
    assertThat(snapshot.clones()).isNull();
    assertThat(snapshot.uniqueCloners()).isNull();
    assertThat(snapshot.stars()).isEqualTo(10L);
    assertThat(snapshot.table())
        .singleElement()
        .satisfies(row -> {
          assertThat(row.views()).isNull();
          assertThat(row.stars()).isEqualTo(10L);
        });
  }

  @Test
  void repositoryWithoutStoredTrafficCountsAsZeroNotMissing() {
    Repository withData = repository(1L, "pulse", "northstar/pulse", 10);
    Repository empty = repository(2L, "beacon", "northstar/beacon", 20);

    PortfolioSnapshot snapshot =
        PortfolioSnapshotBuilder.build(
            List.of(withData, empty),
            List.of(withData, empty),
            List.of(withData),
            Map.of(1L, new TrafficTotals(7, 3, 2, 1)));

    assertThat(snapshot.views()).isEqualTo(7L);
    assertThat(snapshot.uniqueCloners()).isEqualTo(1L);
    assertThat(snapshot.stars()).isEqualTo(10L);
    assertThat(snapshot.table())
        .extracting(
            PortfolioDashboardService.RepositoryMetrics::id,
            PortfolioDashboardService.RepositoryMetrics::visitors,
            PortfolioDashboardService.RepositoryMetrics::stars)
        .containsExactly(tuple(1L, 3L, 10), tuple(2L, 0L, null));
  }

  @Test
  void modulesDeniedPerRepositoryKeepRowsButHideMetricsAndExcludeTotals() {
    Repository visible = repository(1L, "pulse", "northstar/pulse", 10);
    Repository hidden = repository(2L, "beacon", "northstar/beacon", 20);

    PortfolioSnapshot snapshot =
        PortfolioSnapshotBuilder.build(
            List.of(visible, hidden),
            List.of(visible),
            List.of(hidden),
            Map.of(1L, new TrafficTotals(7, 3, 2, 1), 2L, new TrafficTotals(900, 900, 900, 900)));

    assertThat(snapshot.views()).isEqualTo(7L);
    assertThat(snapshot.uniqueCloners()).isEqualTo(1L);
    assertThat(snapshot.stars()).isEqualTo(20L);
    assertThat(snapshot.table().get(1).views()).isNull();
    assertThat(snapshot.table().get(0).stars()).isNull();
  }

  private static Repository repository(long id, String name, String fullName, int stars) {
    return new Repository(
        id,
        1000L + id,
        1L,
        name,
        fullName,
        null,
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        stars,
        0,
        0,
        0,
        0,
        true,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }
}

package com.kholodilin.repogrowth.portfolio.service;

import com.kholodilin.repogrowth.portfolio.util.PortfolioSnapshotBuilder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.portfolio.service.PortfolioDashboardService.PortfolioSnapshot;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PortfolioSnapshotBuilderTest {

  @Mock TrafficReadService trafficReads;

  @Test
  void aggregatesTrafficAndStatsAcrossTrackedRepositories() {
    LocalDate from = LocalDate.of(2026, 11, 1);
    Repository left = repository(1L, "pulse", "northstar/pulse", 10);
    Repository right = repository(2L, "beacon", "northstar/beacon", 20);
    when(trafficReads.totals(1L, from)).thenReturn(new TrafficTotals(100, 40, 10, 5));
    when(trafficReads.totals(2L, from)).thenReturn(new TrafficTotals(50, 20, 4, 2));

    PortfolioSnapshot snapshot =
        PortfolioSnapshotBuilder.build(
            from, List.of(left, right), List.of(left, right), List.of(left, right), trafficReads);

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
    LocalDate from = LocalDate.of(2026, 11, 1);
    Repository only = repository(1L, "pulse", "northstar/pulse", 10);

    PortfolioSnapshot snapshot =
        PortfolioSnapshotBuilder.build(from, List.of(only), List.of(), List.of(only), trafficReads);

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

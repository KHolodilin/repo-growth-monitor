package com.kholodilin.repogrowth.stats.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.common.model.period.DashboardPeriod;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.stats.model.RepositoryStatDay;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class OwnerStatsHistoryBuilderTest {
  private static final LocalDate DAY = LocalDate.of(2026, 12, 1);
  private static final DashboardPeriod PERIOD =
      DashboardPeriod.of(Period.D7, DAY, DAY.minusDays(30));

  @Test
  void emptyRepositorySetReturnsMissingTotals() {
    var history = OwnerStatsHistoryBuilder.build(List.of(), PERIOD, List.of(), List.of());
    assertThat(history.points()).isEmpty();
    assertThat(history.totals().stars().value()).isNull();
  }

  @Test
  void completeTipsAndDailyRowsAggregateUniqueContributors() {
    RepositoryStatDay tipA =
        new RepositoryStatDay(
            1L, "a/one", DAY, 10, 2, 3, 2, Arrays.asList("Alice", " bob ", "", null));
    RepositoryStatDay tipB =
        new RepositoryStatDay(2L, "a/two", DAY, 4, 1, 1, 1, List.of("ALICE", "cara"));
    RepositoryStatDay dayA =
        new RepositoryStatDay(1L, "a/one", DAY.minusDays(1), 9, 2, 3, 2, List.of("alice"));
    RepositoryStatDay dayB =
        new RepositoryStatDay(2L, "a/two", DAY.minusDays(1), 4, 1, 1, 1, List.of("bob"));
    var history =
        OwnerStatsHistoryBuilder.build(
            List.of(1L, 2L), PERIOD, List.of(dayA, dayB), List.of(tipA, tipB));
    assertThat(history.totals().stars().value()).isEqualTo(14);
    assertThat(history.totals().contributors().value()).isEqualTo(3);
    assertThat(history.points()).hasSize(1);
    assertThat(history.points().getFirst().contributors()).isEqualTo(2);
  }

  @Test
  void incompleteTipsAndMissingLoginsLeaveContributorTotalsOpen() {
    RepositoryStatDay tip =
        new RepositoryStatDay(1L, "a/one", DAY, 10, 2, 3, 2, null);
    RepositoryStatDay partialDay =
        new RepositoryStatDay(1L, "a/one", DAY.minusDays(1), 9, 2, 3, 2, null);
    var history =
        OwnerStatsHistoryBuilder.build(List.of(1L, 2L), PERIOD, List.of(partialDay), List.of(tip));
    assertThat(history.totals().stars().value()).isNull();
    assertThat(history.totals().contributors().value()).isNull();
    assertThat(history.points().getFirst().stars()).isNull();
    assertThat(history.points().getFirst().contributors()).isNull();
  }
}

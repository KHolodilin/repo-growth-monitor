package com.kholodilin.repogrowth.badges.service.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class PortfolioGrowthAggregatorTest {

  @Test
  void aggregateReturnsEmptyWhenNoCompleteDays() {
    TreeMap<LocalDate, Long> daily = new TreeMap<>();
    daily.put(LocalDate.of(2024, 2, 1), 10L);
    Map<LocalDate, Set<Long>> observed = Map.of(LocalDate.of(2024, 2, 1), Set.of(1L));
    PortfolioGrowthAggregator.Series series =
        PortfolioGrowthAggregator.aggregate(
            daily, observed, 2, Period.D30, PortfolioGrowthConfig.Mode.TOTAL_STARS);
    assertThat(series.points()).isEmpty();
    assertThat(series.total()).isNull();
    assertThat(series.gained()).isNull();
  }

  @Test
  void aggregateTrafficIncrementsHandlesNullAndEmpty() {
    assertThat(
            PortfolioGrowthAggregator.aggregateTrafficIncrements(
                    null, Period.D30, PortfolioGrowthConfig.Mode.TOTAL_STARS)
                .points())
        .isEmpty();
    assertThat(
            PortfolioGrowthAggregator.aggregateTrafficIncrements(
                    new TreeMap<>(), Period.D30, PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY)
                .total())
        .isNull();
  }

  @Test
  void trafficIncrementsAccumulateForTotalAndKeepDailyGains() {
    TreeMap<LocalDate, Long> daily = new TreeMap<>();
    daily.put(LocalDate.of(2024, 2, 1), 10L);
    daily.put(LocalDate.of(2024, 2, 2), 5L);

    PortfolioGrowthAggregator.Series total =
        PortfolioGrowthAggregator.aggregateTrafficIncrements(
            daily, Period.D30, PortfolioGrowthConfig.Mode.TOTAL_STARS);
    assertThat(total.points()).extracting(p -> p.value()).containsExactly(10L, 15L);
    assertThat(total.total()).isEqualTo(15L);
    assertThat(total.gained()).isEqualTo(15L);

    PortfolioGrowthAggregator.Series gains =
        PortfolioGrowthAggregator.aggregateTrafficIncrements(
            daily, Period.D30, PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY);
    assertThat(gains.points()).extracting(p -> p.value()).containsExactly(10L, 5L);
    assertThat(gains.total()).isEqualTo(15L);
    assertThat(gains.gained()).isEqualTo(15L);
  }

  @Test
  void allTimeTotalUsesLastOfMonthNotSumOrMax() {
    TreeMap<LocalDate, Long> daily = new TreeMap<>();
    daily.put(LocalDate.of(2024, 1, 1), 10L);
    daily.put(LocalDate.of(2024, 1, 15), 40L); // mid-month max
    daily.put(LocalDate.of(2024, 1, 31), 25L); // last-of-month lower than max
    daily.put(LocalDate.of(2024, 2, 10), 30L);
    Map<LocalDate, Set<Long>> observed =
        Map.of(
            LocalDate.of(2024, 1, 1), Set.of(1L),
            LocalDate.of(2024, 1, 15), Set.of(1L),
            LocalDate.of(2024, 1, 31), Set.of(1L),
            LocalDate.of(2024, 2, 10), Set.of(1L));

    PortfolioGrowthAggregator.Series series =
        PortfolioGrowthAggregator.aggregate(
            daily, observed, 1, Period.ALL, PortfolioGrowthConfig.Mode.TOTAL_STARS);

    assertThat(series.points()).extracting(p -> p.value()).containsExactly(25L, 30L);
    assertThat(series.points())
        .extracting(p -> p.date())
        .containsExactly(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 2, 1));
    assertThat(series.total()).isEqualTo(30L);
    assertThat(series.gained()).isEqualTo(20L);
  }

  @Test
  void allTimeGainsAreMonthlySignedSums() {
    TreeMap<LocalDate, Long> daily = new TreeMap<>();
    daily.put(LocalDate.of(2024, 1, 1), 10L);
    daily.put(LocalDate.of(2024, 1, 10), 15L); // +5
    daily.put(LocalDate.of(2024, 1, 20), 12L); // -3
    daily.put(LocalDate.of(2024, 2, 5), 20L); // +8
    Map<LocalDate, Set<Long>> observed =
        Map.of(
            LocalDate.of(2024, 1, 1), Set.of(1L),
            LocalDate.of(2024, 1, 10), Set.of(1L),
            LocalDate.of(2024, 1, 20), Set.of(1L),
            LocalDate.of(2024, 2, 5), Set.of(1L));

    PortfolioGrowthAggregator.Series series =
        PortfolioGrowthAggregator.aggregate(
            daily, observed, 1, Period.ALL, PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY);

    assertThat(series.points()).extracting(p -> p.value()).containsExactly(2L, 8L);
    assertThat(series.gained()).isEqualTo(10L);
    assertThat(series.total()).isEqualTo(20L);
  }

  @Test
  void firstObservationIsNotAGain() {
    TreeMap<LocalDate, Long> daily = new TreeMap<>();
    daily.put(LocalDate.of(2024, 3, 1), 100L);
    Map<LocalDate, Set<Long>> observed = Map.of(LocalDate.of(2024, 3, 1), Set.of(1L));

    PortfolioGrowthAggregator.Series series =
        PortfolioGrowthAggregator.aggregate(
            daily, observed, 1, Period.D30, PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY);

    assertThat(series.points()).isEmpty();
    assertThat(series.total()).isEqualTo(100L);
    assertThat(series.gained()).isNull();
  }

  @Test
  void y1TotalGroupsWeeklyLastKnown() {
    TreeMap<LocalDate, Long> daily = new TreeMap<>();
    // Monday week start 2024-01-01 is Monday
    daily.put(LocalDate.of(2024, 1, 1), 5L);
    daily.put(LocalDate.of(2024, 1, 3), 8L);
    daily.put(LocalDate.of(2024, 1, 8), 9L);
    Map<LocalDate, Set<Long>> observed =
        Map.of(
            LocalDate.of(2024, 1, 1), Set.of(1L),
            LocalDate.of(2024, 1, 3), Set.of(1L),
            LocalDate.of(2024, 1, 8), Set.of(1L));

    PortfolioGrowthAggregator.Series series =
        PortfolioGrowthAggregator.aggregate(
            daily, observed, 1, Period.Y1, PortfolioGrowthConfig.Mode.TOTAL_STARS);

    assertThat(series.points()).extracting(p -> p.value()).containsExactly(8L, 9L);
    assertThat(series.points())
        .extracting(p -> p.date())
        .containsExactly(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 8));
  }
}

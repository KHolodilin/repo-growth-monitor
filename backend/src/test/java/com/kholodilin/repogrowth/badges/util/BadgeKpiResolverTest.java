package com.kholodilin.repogrowth.badges.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.common.model.kpi.Coverage;
import com.kholodilin.repogrowth.common.model.kpi.DataStatus;
import com.kholodilin.repogrowth.common.model.kpi.KpiChange;
import com.kholodilin.repogrowth.common.model.kpi.KpiValue;
import com.kholodilin.repogrowth.common.model.kpi.Unit;
import com.kholodilin.repogrowth.stats.model.StatsKpiResponse;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryPoint;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsHistoryResponse;
import com.kholodilin.repogrowth.stats.service.StatsReadService.StatsTotals;
import com.kholodilin.repogrowth.traffic.model.TrafficKpiResponse;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService.DailyHistoryResponse;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService.DailyPoint;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BadgeKpiResolverTest {
  private static final Instant AS_OF = Instant.parse("2026-12-01T00:00:00Z");
  private static final Coverage COVERAGE = new Coverage(7, 7, "days");

  @Test
  void putMetricCoversRepositoriesProfileViewsAndKpiNulls() {
    Map<BadgeMetric, BadgeMetricsSnapshot.MetricValue> metrics = new EnumMap<>(BadgeMetric.class);
    BadgeKpiResolver.putMetric(metrics, BadgeMetric.REPOSITORIES, null, null, 4);
    BadgeKpiResolver.putMetric(metrics, BadgeMetric.PROFILE_VIEWS, stats(), traffic(), 4);
    BadgeKpiResolver.putMetric(metrics, BadgeMetric.STARS, null, traffic(), 4);
    BadgeKpiResolver.putMetric(metrics, BadgeMetric.VIEWS, stats(), null, 4);
    BadgeKpiResolver.putMetric(metrics, BadgeMetric.FORKS, stats(), traffic(), 4);
    BadgeKpiResolver.putMetric(metrics, BadgeMetric.WATCHERS, stats(), traffic(), 4);
    BadgeKpiResolver.putMetric(metrics, BadgeMetric.UNIQUE_CONTRIBUTORS, stats(), traffic(), 4);
    BadgeKpiResolver.putMetric(metrics, BadgeMetric.VISITORS, stats(), traffic(), 4);
    BadgeKpiResolver.putMetric(metrics, BadgeMetric.UNIQUE_CLONERS, stats(), traffic(), 4);
    BadgeKpiResolver.putMetric(metrics, BadgeMetric.CLONES, stats(), traffic(), 4);

    assertThat(metrics.get(BadgeMetric.REPOSITORIES).value()).isEqualTo(4L);
    assertThat(metrics).doesNotContainKey(BadgeMetric.PROFILE_VIEWS);
    assertThat(metrics.get(BadgeMetric.STARS).missing()).isTrue();
    assertThat(metrics.get(BadgeMetric.VIEWS).missing()).isTrue();
    assertThat(metrics.get(BadgeMetric.FORKS).value()).isEqualTo(3L);
    assertThat(metrics.get(BadgeMetric.CLONES).missing()).isTrue();
    assertThat(BadgeKpiResolver.resolveKpi(BadgeMetric.CLONES, stats(), traffic())).isNull();
  }

  @Test
  void fromKpiTreatsMissingNullValueAndPartialChangeFields() {
    assertThat(BadgeKpiResolver.fromKpi(null).missing()).isTrue();
    assertThat(BadgeKpiResolver.fromKpi(kpi(null, DataStatus.COMPLETE, null)).missing()).isTrue();
    assertThat(
            BadgeKpiResolver.fromKpi(kpi(BigDecimal.TEN, DataStatus.MISSING, null)).missing())
        .isTrue();
    assertThat(
            BadgeKpiResolver.fromKpi(
                    kpi(BigDecimal.valueOf(12), DataStatus.COMPLETE, new KpiChange(null, null)))
                .change())
        .isNull();
    BadgeMetricsSnapshot.MetricValue withPercent =
        BadgeKpiResolver.fromKpi(
            kpi(
                BigDecimal.valueOf(12),
                DataStatus.COMPLETE,
                new KpiChange(BigDecimal.valueOf(2), BigDecimal.valueOf(20))));
    assertThat(withPercent.change()).isEqualTo(2L);
    assertThat(withPercent.changePercent()).isEqualTo(20.0);
    BadgeMetricsSnapshot.MetricValue absoluteOnly =
        BadgeKpiResolver.fromKpi(
            kpi(
                BigDecimal.valueOf(12),
                DataStatus.PARTIAL,
                new KpiChange(BigDecimal.ONE, null)));
    assertThat(absoluteOnly.change()).isEqualTo(1L);
    assertThat(absoluteOnly.changePercent()).isNull();
  }

  @Test
  void sparklinesSkipNullPointsAndUnknownMetrics() {
    Map<BadgeMetric, List<ChartPoint>> sparklines = new EnumMap<>(BadgeMetric.class);
    StatsHistoryResponse statsHistory =
        new StatsHistoryResponse(
            null,
            "1",
            null,
            null,
            new StatsTotals(null, null, null, null),
            List.of(
                new StatsHistoryPoint(LocalDate.parse("2026-11-01"), 10, null, 2, 1),
                new StatsHistoryPoint(LocalDate.parse("2026-11-02"), null, 3, 2, 1)));
    DailyHistoryResponse trafficHistory =
        new DailyHistoryResponse(
            null,
            "1",
            null,
            null,
            List.of(
                new DailyPoint(LocalDate.parse("2026-11-01"), 5L, null, 1L, 1L),
                new DailyPoint(LocalDate.parse("2026-11-02"), null, 2L, 1L, 1L)),
            null,
            null);

    BadgeKpiResolver.putSparkline(sparklines, BadgeMetric.STARS, statsHistory, trafficHistory);
    BadgeKpiResolver.putSparkline(sparklines, BadgeMetric.VIEWS, statsHistory, trafficHistory);
    BadgeKpiResolver.putSparkline(sparklines, BadgeMetric.REPOSITORIES, statsHistory, trafficHistory);
    BadgeKpiResolver.putSparkline(sparklines, BadgeMetric.STARS, null, trafficHistory);
    BadgeKpiResolver.putSparkline(sparklines, BadgeMetric.VIEWS, statsHistory, null);

    assertThat(sparklines.get(BadgeMetric.STARS)).hasSize(1);
    assertThat(sparklines.get(BadgeMetric.VIEWS)).hasSize(1);
    assertThat(BadgeKpiResolver.statsSparkline(BadgeMetric.VIEWS, statsHistory.points())).isEmpty();
    assertThat(BadgeKpiResolver.trafficSparkline(BadgeMetric.STARS, trafficHistory.points()))
        .isEmpty();
    assertThat(BadgeKpiResolver.statsSparkline(BadgeMetric.FORKS, statsHistory.points()))
        .extracting(ChartPoint::value)
        .containsExactly(3L);
    assertThat(BadgeKpiResolver.trafficSparkline(BadgeMetric.VISITORS, trafficHistory.points()))
        .extracting(ChartPoint::value)
        .containsExactly(2L);
    assertThat(BadgeKpiResolver.statsSparkline(BadgeMetric.WATCHERS, statsHistory.points()))
        .hasSize(2);
    assertThat(
            BadgeKpiResolver.statsSparkline(BadgeMetric.UNIQUE_CONTRIBUTORS, statsHistory.points()))
        .hasSize(2);
    assertThat(BadgeKpiResolver.trafficSparkline(BadgeMetric.UNIQUE_CLONERS, trafficHistory.points()))
        .hasSize(2);
  }

  private static StatsKpiResponse stats() {
    return new StatsKpiResponse(
        null,
        "1",
        null,
        null,
        null,
        new StatsKpiResponse.Metrics(
            kpi(BigDecimal.TEN, DataStatus.COMPLETE, null),
            kpi(BigDecimal.valueOf(3), DataStatus.COMPLETE, null),
            kpi(BigDecimal.valueOf(2), DataStatus.COMPLETE, null),
            kpi(BigDecimal.ONE, DataStatus.COMPLETE, null)));
  }

  private static TrafficKpiResponse traffic() {
    return new TrafficKpiResponse(
        null,
        "1",
        null,
        null,
        null,
        new TrafficKpiResponse.Metrics(
            kpi(BigDecimal.valueOf(20), DataStatus.COMPLETE, null),
            kpi(BigDecimal.valueOf(8), DataStatus.COMPLETE, null),
            kpi(BigDecimal.valueOf(4), DataStatus.COMPLETE, null),
            kpi(BigDecimal.valueOf(3), DataStatus.COMPLETE, null)));
  }

  private static KpiValue kpi(BigDecimal value, DataStatus status, KpiChange change) {
    return new KpiValue(value, Unit.COUNT, status, change, COVERAGE, AS_OF);
  }
}

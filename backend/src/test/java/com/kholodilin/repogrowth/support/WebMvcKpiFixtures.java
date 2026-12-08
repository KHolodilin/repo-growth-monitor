package com.kholodilin.repogrowth.support;

import com.kholodilin.repogrowth.common.model.kpi.Coverage;
import com.kholodilin.repogrowth.common.model.kpi.DataStatus;
import com.kholodilin.repogrowth.common.model.kpi.KpiChange;
import com.kholodilin.repogrowth.common.model.kpi.KpiScope;
import com.kholodilin.repogrowth.common.model.kpi.KpiValue;
import com.kholodilin.repogrowth.common.model.kpi.Unit;
import com.kholodilin.repogrowth.common.model.period.DateRange;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.search.service.SearchKpiResponse;
import com.kholodilin.repogrowth.stats.service.StatsKpiResponse;
import com.kholodilin.repogrowth.topics.service.TopicsKpiResponse;
import com.kholodilin.repogrowth.traffic.service.TrafficKpiResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Typed KPI payloads for WebMvc slices — null stubs leave null-return mutants alive. */
public final class WebMvcKpiFixtures {
  private WebMvcKpiFixtures() {}

  public static KpiValue count(long value) {
    return new KpiValue(
        BigDecimal.valueOf(value),
        Unit.COUNT,
        DataStatus.COMPLETE,
        new KpiChange(BigDecimal.ONE, BigDecimal.TEN),
        new Coverage(7, 7, "days"),
        Instant.parse("2026-09-23T06:00:00Z"));
  }

  public static DateRange range() {
    return new DateRange(LocalDate.of(2026, 9, 17), LocalDate.of(2026, 9, 23));
  }

  public static TrafficKpiResponse traffic(KpiScope scope, String scopeId) {
    KpiValue v = count(10);
    return new TrafficKpiResponse(
        scope, scopeId, Period.D7, range(), null, new TrafficKpiResponse.Metrics(v, v, v, v));
  }

  public static StatsKpiResponse stats(KpiScope scope, String scopeId) {
    KpiValue v = count(20);
    return new StatsKpiResponse(
        scope, scopeId, Period.D7, range(), null, new StatsKpiResponse.Metrics(v, v, v, v));
  }

  public static SearchKpiResponse search(KpiScope scope, String scopeId) {
    SearchKpiResponse.BandMetric band =
        new SearchKpiResponse.BandMetric(count(3), List.of(1, 2, 3));
    return new SearchKpiResponse(
        scope,
        scopeId,
        Period.D7,
        range(),
        null,
        new SearchKpiResponse.Metrics(band, band, band),
        new SearchKpiResponse.Usage(1, 5, 4, 0.2));
  }

  public static TopicsKpiResponse topics(KpiScope scope, String scopeId, String topicScope) {
    TopicsKpiResponse.BandMetric band =
        new TopicsKpiResponse.BandMetric(count(4), List.of(4, 5, 6));
    return new TopicsKpiResponse(
        scope,
        scopeId,
        Period.D7,
        range(),
        null,
        topicScope,
        new TopicsKpiResponse.Metrics(band, band, band));
  }
}

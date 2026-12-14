package com.kholodilin.repogrowth.traffic.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.api.CollectionRunResponses;
import com.kholodilin.repogrowth.common.model.kpi.DataStatus;
import com.kholodilin.repogrowth.common.model.kpi.KpiScope;
import com.kholodilin.repogrowth.common.service.PlanningWindow;
import com.kholodilin.repogrowth.traffic.model.PathRow;
import com.kholodilin.repogrowth.traffic.model.PathSnapshot;
import com.kholodilin.repogrowth.traffic.model.ReferrerRow;
import com.kholodilin.repogrowth.traffic.model.ReferrerSnapshot;
import com.kholodilin.repogrowth.traffic.model.SnapshotObservation;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJob;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJobStatus;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionRun;
import com.kholodilin.repogrowth.traffic.model.TrafficDaily;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import com.kholodilin.repogrowth.traffic.repository.TrafficJdbcRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TrafficReadServiceTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 11, 10);
  private static final LocalDate YESTERDAY = TODAY.minusDays(1);
  private static final LocalDate CURRENT_FROM = TODAY.minusDays(6);
  private static final LocalDate PREVIOUS_TO = CURRENT_FROM.minusDays(1);
  private static final Clock CLOCK =
      Clock.fixed(TODAY.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC);

  @Mock TrafficJdbcRepository traffic;
  @Mock TrafficCollectionProbe collections;
  @Mock TrafficCollectionRunMapper collectionRunMapper;
  @Mock PlanningWindow planningWindow;

  TrafficReadService service;

  @BeforeEach
  void setUp() {
    service =
        new TrafficReadService(traffic, collections, collectionRunMapper, planningWindow, CLOCK);
  }

  @Test
  void repositoryKpiReturnsComparableCompleteMetrics() {
    stubCompleteSevenDayCoverage(Set.of(13L));
    when(traffic.totalsInRange(eq(13L), any(), any()))
        .thenAnswer(invocation -> {
          LocalDate from = invocation.getArgument(1);
          LocalDate to = invocation.getArgument(2);
          if (from.equals(CURRENT_FROM) && to.equals(YESTERDAY)) {
            return new TrafficTotals(70, 35, 14, 7);
          }
          if (!from.isAfter(PREVIOUS_TO) && !to.isBefore(PREVIOUS_TO.minusDays(5))) {
            return new TrafficTotals(50, 25, 10, 5);
          }
          return new TrafficTotals(0, 0, 0, 0);
        });

    var kpi = service.repositoryKpi(13L, "7d");

    assertThat(kpi.scope()).isEqualTo(KpiScope.REPOSITORY);
    assertThat(kpi.scopeId()).isEqualTo("13");
    assertThat(kpi.period().wire()).isEqualTo("7d");
    assertThat(kpi.range().from()).isEqualTo(CURRENT_FROM);
    assertThat(kpi.range().to()).isEqualTo(TODAY);
    assertThat(kpi.comparison()).isNotNull();
    assertThat(kpi.comparison().from()).isEqualTo(PREVIOUS_TO.minusDays(6));
    assertThat(kpi.comparison().to()).isEqualTo(PREVIOUS_TO);

    assertThat(kpi.metrics().views().dataStatus()).isEqualTo(DataStatus.COMPLETE);
    assertThat(kpi.metrics().views().value()).isEqualByComparingTo("70");
    assertThat(kpi.metrics().views().coverage().observed()).isEqualTo(6);
    assertThat(kpi.metrics().views().coverage().expected()).isEqualTo(6);
    assertThat(kpi.metrics().views().change().absolute()).isEqualByComparingTo("20");
    assertThat(kpi.metrics().views().change().percent())
        .isEqualByComparingTo(BigDecimal.valueOf(40.0));

    assertThat(kpi.metrics().visitors().value()).isEqualByComparingTo("35");
    assertThat(kpi.metrics().visitors().change().absolute()).isEqualByComparingTo("10");
    assertThat(kpi.metrics().clones().value()).isEqualByComparingTo("14");
    assertThat(kpi.metrics().clones().change().absolute()).isEqualByComparingTo("4");
    assertThat(kpi.metrics().uniqueCloners().value()).isEqualByComparingTo("7");
    assertThat(kpi.metrics().uniqueCloners().change().absolute()).isEqualByComparingTo("2");
  }

  @Test
  void ownerKpiAggregatesReadableRepositories() {
    stubCompleteSevenDayCoverage(Set.of(13L, 14L));
    when(traffic.totalsInRange(eq(13L), any(), any()))
        .thenAnswer(invocation -> {
          LocalDate from = invocation.getArgument(1);
          LocalDate to = invocation.getArgument(2);
          if (from.equals(CURRENT_FROM) && to.equals(YESTERDAY)) {
            return new TrafficTotals(40, 20, 8, 4);
          }
          return new TrafficTotals(10, 5, 2, 1);
        });
    when(traffic.totalsInRange(eq(14L), any(), any()))
        .thenAnswer(invocation -> {
          LocalDate from = invocation.getArgument(1);
          LocalDate to = invocation.getArgument(2);
          if (from.equals(CURRENT_FROM) && to.equals(YESTERDAY)) {
            return new TrafficTotals(60, 30, 12, 6);
          }
          return new TrafficTotals(20, 10, 4, 2);
        });

    var kpi = service.ownerKpi(1L, List.of(13L, 14L), "7d");

    assertThat(kpi.scope()).isEqualTo(KpiScope.OWNER);
    assertThat(kpi.scopeId()).isEqualTo("1");
    assertThat(kpi.period().wire()).isEqualTo("7d");
    assertThat(kpi.metrics().views().dataStatus()).isEqualTo(DataStatus.COMPLETE);
    assertThat(kpi.metrics().views().value()).isEqualByComparingTo("100");
    assertThat(kpi.metrics().visitors().value()).isEqualByComparingTo("50");
    assertThat(kpi.metrics().clones().value()).isEqualByComparingTo("20");
    assertThat(kpi.metrics().uniqueCloners().value()).isEqualByComparingTo("10");
    assertThat(kpi.metrics().views().change().absolute()).isEqualByComparingTo("70");
    assertThat(kpi.metrics().views().coverage().expected()).isEqualTo(12);
    assertThat(kpi.metrics().views().coverage().observed()).isEqualTo(12);
  }

  @Test
  void repositoryKpiPartialWhenCoverageIncomplete() {
    when(traffic.observedDays(eq(Set.of(13L)), any(), any())).thenReturn(3L);
    when(traffic.totalsInRange(eq(13L), any(), any())).thenReturn(new TrafficTotals(9, 3, 1, 1));

    var kpi = service.repositoryKpi(13L, "7d");

    assertThat(kpi.metrics().views().dataStatus()).isEqualTo(DataStatus.PARTIAL);
    assertThat(kpi.metrics().views().value()).isEqualByComparingTo("9");
    assertThat(kpi.metrics().views().change()).isNull();
  }

  @Test
  void repositoryKpiRejectsUnknownPeriod() {
    assertThatThrownBy(() -> service.repositoryKpi(13L, "3d")).isInstanceOf(ApiException.class);
  }

  @Test
  void dailyHistoryFiltersPublishedEndAndOwnerMarksIncompleteDays() {
    when(traffic.history(13L, TODAY.minusDays(6)))
        .thenReturn(
            List.of(
                day(13L, TODAY.minusDays(2), 5, 2, 1, 1),
                day(13L, TODAY.minusDays(1), 6, 3, 1, 1),
                day(13L, TODAY, 9, 4, 1, 1)));
    when(collections.latestForRepository(13L)).thenReturn(Optional.empty());
    when(collections.find(eq(13L), eq(TODAY))).thenReturn(Optional.empty());
    when(planningWindow.isOpen()).thenReturn(true);
    when(traffic.latestDate(13L)).thenReturn(Optional.of(TODAY.minusDays(1)));
    var history = service.dailyHistory(13L, "7d", true);
    assertThat(history.points())
        .extracting(TrafficReadService.DailyPoint::date)
        .doesNotContain(TODAY);
    assertThat(history.points()).isNotEmpty();
    assertThat(history.lastCollection()).isNull();
    assertThat(history.trafficGap()).isNull();

    when(traffic.historyForRepositories(eq(List.of(13L, 14L)), any()))
        .thenReturn(List.of(day(13L, TODAY.minusDays(1), 5, 2, 1, 1)));
    var ownerHistory = service.ownerDailyHistory(1L, List.of(13L, 14L), "7d");
    assertThat(ownerHistory.points()).anySatisfy(point -> assertThat(point.views()).isNull());
    assertThat(ownerHistory.lastCollection()).isNull();
    assertThat(ownerHistory.trafficGap()).isNull();
  }

  @Test
  void dailyHistoryExposesLastCollectionAndTrafficGap() {
    when(traffic.history(eq(13L), any())).thenReturn(List.of());
    TrafficCollectionRun run =
        new TrafficCollectionRun(
            9L,
            13L,
            TODAY,
            "SUCCESS",
            1,
            1,
            0,
            Instant.parse("2026-11-10T06:00:00Z"),
            Instant.parse("2026-11-10T06:01:00Z"));
    TrafficCollectionJob trafficJob =
        new TrafficCollectionJob(
            1L,
            9L,
            13L,
            TrafficCollectionJob.TRAFFIC,
            TrafficCollectionJobStatus.SUCCESS,
            1,
            Instant.parse("2026-11-10T06:00:00Z"),
            Instant.parse("2026-11-10T06:01:00Z"),
            null,
            null);
    CollectionRunResponses.CollectionRunResponse response =
        new CollectionRunResponses.CollectionRunResponse(
            9L,
            13L,
            TODAY.toString(),
            "SUCCESS",
            1,
            1,
            0,
            Instant.parse("2026-11-10T06:00:00Z"),
            Instant.parse("2026-11-10T06:01:00Z"),
            List.of());
    when(collections.latestForRepository(13L)).thenReturn(Optional.of(run));
    when(collectionRunMapper.toResponse(run)).thenReturn(response);
    when(collections.find(13L, TODAY)).thenReturn(Optional.of(run));
    when(collections.findByRun(9L)).thenReturn(List.of(trafficJob));
    when(planningWindow.isOpen()).thenReturn(true);
    when(traffic.latestDate(13L)).thenReturn(Optional.empty());

    var history = service.dailyHistory(13L, "7d", true);
    assertThat(history.lastCollection()).isEqualTo(response);
    assertThat(history.trafficGap().reason()).isEqualTo("GITHUB_DATA_MISSING");
    var publicHistory = service.dailyHistory(13L, "7d");
    assertThat(publicHistory.points()).isEqualTo(history.points());
    assertThat(publicHistory.lastCollection()).isNull();
    assertThat(publicHistory.trafficGap()).isNull();
  }

  @Test
  void repositoryDelegatesForwardJdbcReads() {
    TrafficTotals totals = new TrafficTotals(1, 1, 1, 1);
    when(traffic.hasTrackedTraffic()).thenReturn(true);
    when(traffic.latestSavedTrafficAt(Set.of(13L)))
        .thenReturn(Instant.parse("2026-11-10T00:00:00Z"));
    when(traffic.totals(13L, CURRENT_FROM)).thenReturn(totals);
    when(traffic.totalsInRange(13L, CURRENT_FROM, YESTERDAY)).thenReturn(totals);
    when(traffic.portfolioTotalsInRange(CURRENT_FROM, YESTERDAY)).thenReturn(totals);
    when(traffic.totalsByTrackedRepository(CURRENT_FROM, YESTERDAY)).thenReturn(List.of());
    when(traffic.dailyByRepository(CURRENT_FROM, YESTERDAY)).thenReturn(List.of());
    when(traffic.trackedTrafficDays(CURRENT_FROM, YESTERDAY)).thenReturn(List.of());
    when(traffic.latestTrackedTrafficDates()).thenReturn(List.of());
    when(traffic.latestDate(13L)).thenReturn(Optional.of(YESTERDAY));
    when(traffic.observedDays(Set.of(13L), CURRENT_FROM, YESTERDAY)).thenReturn(3L);
    when(traffic.observedDaysByRepository(Set.of(13L), CURRENT_FROM, YESTERDAY))
        .thenReturn(java.util.Map.of(13L, 3L));
    when(traffic.totalsByRepository(Set.of(13L), CURRENT_FROM, YESTERDAY))
        .thenReturn(java.util.Map.of(13L, totals));
    when(traffic.history(13L, CURRENT_FROM)).thenReturn(List.of());
    when(traffic.earliestReferrerSnapshotDate(13L)).thenReturn(Optional.of(CURRENT_FROM));
    when(traffic.earliestPathSnapshotDate(13L, true)).thenReturn(Optional.of(CURRENT_FROM));
    when(traffic.referrerSnapshotsForDelta(13L, CURRENT_FROM, YESTERDAY)).thenReturn(List.of());
    when(traffic.pathSnapshotsForDelta(13L, CURRENT_FROM, YESTERDAY, false)).thenReturn(List.of());

    assertThat(service.hasTrackedTraffic()).isTrue();
    assertThat(service.latestSavedTrafficAt(Set.of(13L))).isNotNull();
    assertThat(service.totals(13L, CURRENT_FROM)).isEqualTo(totals);
    assertThat(service.totalsInRange(13L, CURRENT_FROM, YESTERDAY)).isEqualTo(totals);
    assertThat(service.portfolioTotalsInRange(CURRENT_FROM, YESTERDAY)).isEqualTo(totals);
    assertThat(service.totalsByTrackedRepository(CURRENT_FROM, YESTERDAY)).isEmpty();
    assertThat(service.dailyByRepository(CURRENT_FROM, YESTERDAY)).isEmpty();
    assertThat(service.trackedTrafficDays(CURRENT_FROM, YESTERDAY)).isEmpty();
    assertThat(service.latestTrackedTrafficDates()).isEmpty();
    assertThat(service.latestDate(13L)).contains(YESTERDAY);
    assertThat(service.observedDays(Set.of(13L), CURRENT_FROM, YESTERDAY)).isEqualTo(3L);
    assertThat(service.observedDaysByRepository(Set.of(13L), CURRENT_FROM, YESTERDAY))
        .containsEntry(13L, 3L);
    assertThat(service.totalsByRepository(Set.of(13L), CURRENT_FROM, YESTERDAY))
        .containsEntry(13L, totals);
    assertThat(service.history(13L, CURRENT_FROM)).isEmpty();
    assertThat(service.earliestReferrerSnapshotDate(13L)).contains(CURRENT_FROM);
    assertThat(service.earliestPathSnapshotDate(13L, true)).contains(CURRENT_FROM);
    assertThat(service.referrerSnapshotsForDelta(13L, CURRENT_FROM, YESTERDAY)).isEmpty();
    assertThat(service.pathSnapshotsForDelta(13L, CURRENT_FROM, YESTERDAY, false)).isEmpty();
  }

  @Test
  void latestSnapshotsAndHistoriesUseDedicatedKinds() {
    Instant at = Instant.parse("2026-11-09T12:00:00Z");
    when(traffic.latestReferrerSnapshot(13L))
        .thenReturn(new ReferrerSnapshot(at, List.of(new ReferrerRow("github.com", 8, 3))));
    when(traffic.latestPathSnapshot(13L, false))
        .thenReturn(
            new PathSnapshot(at, List.of(new PathRow("/acme/outbox", "Home", 6, 2, false))));
    assertThat(service.latestReferrers(13L).rows()).hasSize(1);
    assertThat(service.latestPaths(13L, false).rows().get(0).title()).isEqualTo("Home");
    assertThat(service.latestPaths(13L, false).rows().get(0).servicePath()).isFalse();

    when(traffic.referrerSnapshotsForDelta(eq(13L), any(), any()))
        .thenReturn(
            List.of(
                new SnapshotObservation(TODAY.minusDays(2), "github.com", null, 4, 2),
                new SnapshotObservation(TODAY.minusDays(1), "github.com", null, 8, 3)));
    when(traffic.pathSnapshotsForDelta(eq(13L), any(), any(), anyBoolean()))
        .thenReturn(
            List.of(new SnapshotObservation(TODAY.minusDays(1), "/acme/outbox", "Home", 6, 2)));
    when(traffic.earliestPathSnapshotDate(13L, true)).thenReturn(Optional.of(TODAY.minusDays(20)));

    assertThat(service.referrerHistory(13L, "7d", null).kind()).isEqualTo("REFERRERS");
    assertThat(service.pathHistory(13L, "7d", null, false).kind()).isEqualTo("PATHS");
    assertThat(service.snapshotHistory(13L, "paths", "all", null, true).kind()).isEqualTo("PATHS");
    assertThat(service.snapshotHistory(13L, null, null, 3, false).days()).isEqualTo(3);
    assertThatThrownBy(() -> service.snapshotHistory(13L, "other", "7d", null, false))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Unknown snapshot kind");
  }

  @Test
  void missingCoverageYieldsMissingKpiValues() {
    when(traffic.observedDays(eq(Set.of(13L)), any(), any())).thenReturn(0L);
    when(traffic.totalsInRange(eq(13L), any(), any())).thenReturn(new TrafficTotals(0, 0, 0, 0));
    var kpi = service.repositoryKpi(13L, "7d");
    assertThat(kpi.metrics().views().dataStatus()).isEqualTo(DataStatus.MISSING);
    assertThat(kpi.metrics().views().value()).isNull();
    assertThat(kpi.metrics().views().change()).isNull();
  }

  @Test
  void allTimeHistoryUsesEarliestStoredDay() {
    when(traffic.history(eq(13L), any()))
        .thenReturn(List.of(day(13L, TODAY.minusDays(5), 1, 1, 0, 0)));
    when(traffic.observedDays(eq(Set.of(13L)), any(), any())).thenReturn(1L);
    when(traffic.totalsInRange(eq(13L), any(), any())).thenReturn(new TrafficTotals(1, 1, 0, 0));
    when(traffic.referrerSnapshotsForDelta(eq(13L), any(), any())).thenReturn(List.of());
    var kpi = service.repositoryKpi(13L, "all");
    assertThat(kpi.comparison()).isNull();
    assertThat(service.dailyHistory(13L, "all").points()).isNotEmpty();
    assertThat(service.snapshotHistory(13L, "REFERRERS", null, null, false).days()).isEqualTo(14);
  }

  private void stubCompleteSevenDayCoverage(Set<Long> ids) {
    lenient()
        .when(traffic.observedDays(eq(ids), any(), any()))
        .thenAnswer(invocation -> {
          LocalDate from = invocation.getArgument(1);
          LocalDate to = invocation.getArgument(2);
          long days = java.time.temporal.ChronoUnit.DAYS.between(from, to) + 1;
          return Math.max(0, days) * ids.size();
        });
  }

  private static TrafficDaily day(
      long repositoryId, LocalDate date, int views, int visitors, int clones, int uniqueCloners) {
    return new TrafficDaily(1L, repositoryId, date, views, visitors, clones, uniqueCloners);
  }
}

package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.repository.BadgeAnalyticsJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class BadgeClickStatsServiceTest {
  @Test
  void aggregatesBadgeSeries() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeAnalyticsJdbcRepository analytics = mock(BadgeAnalyticsJdbcRepository.class);
    Clock clock = Clock.fixed(Instant.parse("2024-02-10T00:00:00Z"), ZoneOffset.UTC);
    BadgeClickStatsService service = new BadgeClickStatsService(badges, analytics, clock);

    BadgeRecord badge =
        new BadgeRecord(
            5L,
            "abc",
            1L,
            null,
            null,
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            9,
            4,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findById(5L)).thenReturn(Optional.of(badge));
    when(analytics.range(eq(5L), any(), any()))
        .thenReturn(
            List.of(
                new BadgeAnalyticsJdbcRepository.DailyAggregate(LocalDate.of(2024, 2, 1), 2, 1)));
    var badgeStats = service.badgeStats(5L, "30d");
    assertThat(badgeStats.periodLoads()).isEqualTo(2L);
    assertThat(badgeStats.totalClicks()).isEqualTo(4L);

    when(analytics.range(eq(5L), any(), any())).thenReturn(List.of());
    var all = service.badgeStats(5L, "all");
    assertThat(all.periodLoads()).isZero();
    assertThat(all.period()).isEqualTo("all");
  }
}

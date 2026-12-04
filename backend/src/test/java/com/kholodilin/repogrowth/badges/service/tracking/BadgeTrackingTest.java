package com.kholodilin.repogrowth.badges.service.tracking;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.badges.repository.BadgeAnalyticsJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class BadgeTrackingTest {
  @Test
  void loadAndClickTrackersIncrementCountersAndDailyStats() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeAnalyticsJdbcRepository analytics = mock(BadgeAnalyticsJdbcRepository.class);
    Clock clock = Clock.fixed(Instant.parse("2024-03-01T00:00:00Z"), ZoneOffset.UTC);
    when(badges.incrementLoadCount(9L)).thenReturn(3L);
    when(badges.incrementClickCount(9L)).thenReturn(2L);

    new BadgeLoadTracker(badges, analytics, clock).track(9L);
    verify(badges).incrementLoadCount(9L);
    verify(analytics).incrementLoads(9L, LocalDate.of(2024, 3, 1));

    new BadgeClickTracker(badges, analytics, clock).track(9L);
    verify(badges).incrementClickCount(9L);
    verify(analytics).incrementClicks(9L, LocalDate.of(2024, 3, 1));
  }
}

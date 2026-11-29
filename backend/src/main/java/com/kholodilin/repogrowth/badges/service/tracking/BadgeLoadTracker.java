package com.kholodilin.repogrowth.badges.service.tracking;

import com.kholodilin.repogrowth.badges.repository.BadgeAnalyticsJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BadgeLoadTracker {
  private final BadgeJdbcRepository badges;
  private final BadgeAnalyticsJdbcRepository analytics;
  private final Clock clock;

  public BadgeLoadTracker(
      BadgeJdbcRepository badges, BadgeAnalyticsJdbcRepository analytics, Clock clock) {
    this.badges = badges;
    this.analytics = analytics;
    this.clock = clock;
  }

  @Transactional
  public void track(long badgeId) {
    badges.incrementLoadCount(badgeId);
    analytics.incrementLoads(badgeId, LocalDate.now(clock.withZone(ZoneOffset.UTC)));
  }
}

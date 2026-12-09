package com.kholodilin.repogrowth.badges.service.tracking;

import com.kholodilin.repogrowth.badges.repository.BadgeAnalyticsJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@Service
public class BadgeClickTracker {
  private final BadgeJdbcRepository badges;
  private final BadgeAnalyticsJdbcRepository analytics;
  private final Clock clock;

  @Transactional
  public void track(long badgeId) {
    badges.incrementClickCount(badgeId);
    analytics.incrementClicks(badgeId, LocalDate.now(clock.withZone(ZoneOffset.UTC)));
  }
}

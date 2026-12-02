package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgePeriods;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.repository.BadgeAnalyticsJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.common.model.period.PeriodRanges;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class BadgeClickStatsService {
  private final BadgeJdbcRepository badges;
  private final BadgeAnalyticsJdbcRepository analytics;
  private final Clock clock;

  public BadgeClickStatsService(
      BadgeJdbcRepository badges, BadgeAnalyticsJdbcRepository analytics, Clock clock) {
    this.badges = badges;
    this.analytics = analytics;
    this.clock = clock;
  }

  public ClickStats badgeStats(long badgeId, String periodWire) {
    BadgeRecord badge =
        badges.findById(badgeId).orElseThrow(() -> ApiException.notFound("Badge not found"));
    Period period = BadgePeriods.parse(periodWire);
    LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
    var range = PeriodRanges.resolve(period, today, null);
    List<BadgeAnalyticsJdbcRepository.DailyAggregate> series =
        analytics.range(badge.id(), range.from(), range.to());
    long loads =
        series.stream().mapToLong(BadgeAnalyticsJdbcRepository.DailyAggregate::loads).sum();
    long clicks =
        series.stream().mapToLong(BadgeAnalyticsJdbcRepository.DailyAggregate::clicks).sum();
    return new ClickStats(
        badge.id(),
        badge.publicId(),
        BadgePeriods.wire(period),
        range.from(),
        range.to(),
        loads,
        clicks,
        badge.loadCount(),
        badge.clickCount(),
        series);
  }

  public record ClickStats(
      long id,
      String publicId,
      String period,
      LocalDate from,
      LocalDate to,
      long periodLoads,
      long periodClicks,
      long totalLoads,
      long totalClicks,
      List<BadgeAnalyticsJdbcRepository.DailyAggregate> daily) {}
}

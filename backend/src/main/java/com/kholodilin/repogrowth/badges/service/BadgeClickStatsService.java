package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeKitBlock;
import com.kholodilin.repogrowth.badges.model.BadgePeriods;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.repository.BadgeAnalyticsJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeKitJdbcRepository;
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
  private final BadgeKitJdbcRepository kits;
  private final BadgeAnalyticsJdbcRepository analytics;
  private final Clock clock;

  public BadgeClickStatsService(
      BadgeJdbcRepository badges,
      BadgeKitJdbcRepository kits,
      BadgeAnalyticsJdbcRepository analytics,
      Clock clock) {
    this.badges = badges;
    this.kits = kits;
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

  public ClickStats kitStats(long kitId, String periodWire) {
    kits.findById(kitId).orElseThrow(() -> ApiException.notFound("Badge kit not found"));
    Period period = BadgePeriods.parse(periodWire);
    LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
    var range = PeriodRanges.resolve(period, today, null);
    List<Long> badgeIds = kits.listBlocks(kitId).stream().map(BadgeKitBlock::badgeId).toList();
    List<BadgeAnalyticsJdbcRepository.DailyAggregate> series =
        analytics.rangeForBadges(badgeIds, range.from(), range.to());
    long loads =
        series.stream().mapToLong(BadgeAnalyticsJdbcRepository.DailyAggregate::loads).sum();
    long clicks =
        series.stream().mapToLong(BadgeAnalyticsJdbcRepository.DailyAggregate::clicks).sum();
    long totalLoads = badges.listByKit(kitId).stream().mapToLong(BadgeRecord::loadCount).sum();
    long totalClicks = badges.listByKit(kitId).stream().mapToLong(BadgeRecord::clickCount).sum();
    return new ClickStats(
        kitId,
        null,
        BadgePeriods.wire(period),
        range.from(),
        range.to(),
        loads,
        clicks,
        totalLoads,
        totalClicks,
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

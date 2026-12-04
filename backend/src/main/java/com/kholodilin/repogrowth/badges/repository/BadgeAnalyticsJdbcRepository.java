package com.kholodilin.repogrowth.badges.repository;

import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BadgeAnalyticsJdbcRepository {
  private final JdbcTemplate jdbc;

  public BadgeAnalyticsJdbcRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public void incrementLoads(long badgeId, LocalDate date) {
    jdbc.update(
        """
        INSERT INTO badge_daily_stat(badge_id, stat_date, loads, clicks)
        VALUES (?,?,1,0)
        ON CONFLICT (badge_id, stat_date)
        DO UPDATE SET loads = badge_daily_stat.loads + 1
        """,
        badgeId,
        date);
  }

  public void incrementClicks(long badgeId, LocalDate date) {
    jdbc.update(
        """
        INSERT INTO badge_daily_stat(badge_id, stat_date, loads, clicks)
        VALUES (?,?,0,1)
        ON CONFLICT (badge_id, stat_date)
        DO UPDATE SET clicks = badge_daily_stat.clicks + 1
        """,
        badgeId,
        date);
  }

  public List<DailyAggregate> range(long badgeId, LocalDate fromInclusive, LocalDate toInclusive) {
    return jdbc.query(
        """
        SELECT stat_date, loads, clicks
        FROM badge_daily_stat
        WHERE badge_id=? AND stat_date>=? AND stat_date<=?
        ORDER BY stat_date
        """,
        (rs, rowNum) ->
            new DailyAggregate(
                rs.getObject("stat_date", LocalDate.class),
                rs.getLong("loads"),
                rs.getLong("clicks")),
        badgeId,
        fromInclusive,
        toInclusive);
  }

  public List<DailyAggregate> rangeForBadges(
      List<Long> badgeIds, LocalDate fromInclusive, LocalDate toInclusive) {
    if (badgeIds == null || badgeIds.isEmpty()) {
      return List.of();
    }
    String placeholders = String.join(",", badgeIds.stream().map(id -> "?").toList());
    Object[] args = new Object[badgeIds.size() + 2];
    for (int i = 0; i < badgeIds.size(); i++) {
      args[i] = badgeIds.get(i);
    }
    args[badgeIds.size()] = fromInclusive;
    args[badgeIds.size() + 1] = toInclusive;
    String sql =
        "SELECT stat_date, SUM(loads) AS loads, SUM(clicks) AS clicks"
            + " FROM badge_daily_stat"
            + " WHERE badge_id IN ("
            + placeholders
            + ") AND stat_date>=? AND stat_date<=?"
            + " GROUP BY stat_date ORDER BY stat_date";
    return jdbc.query(
        sql,
        (rs, rowNum) ->
            new DailyAggregate(
                rs.getObject("stat_date", LocalDate.class),
                rs.getLong("loads"),
                rs.getLong("clicks")),
        args);
  }

  public int deleteOlderThan(LocalDate cutoffExclusive) {
    return jdbc.update("DELETE FROM badge_daily_stat WHERE stat_date < ?", cutoffExclusive);
  }

  public int deleteForBadge(long badgeId) {
    return jdbc.update("DELETE FROM badge_daily_stat WHERE badge_id=?", badgeId);
  }

  public record DailyAggregate(LocalDate date, long loads, long clicks) {}
}

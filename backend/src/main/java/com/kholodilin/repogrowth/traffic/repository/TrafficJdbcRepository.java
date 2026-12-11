package com.kholodilin.repogrowth.traffic.repository;

import com.kholodilin.repogrowth.common.util.SqlTime;
import com.kholodilin.repogrowth.traffic.model.DailyTotals;
import com.kholodilin.repogrowth.traffic.model.LatestTrafficDate;
import com.kholodilin.repogrowth.traffic.model.PathRow;
import com.kholodilin.repogrowth.traffic.model.PathSnapshot;
import com.kholodilin.repogrowth.traffic.model.ReferrerRow;
import com.kholodilin.repogrowth.traffic.model.ReferrerSnapshot;
import com.kholodilin.repogrowth.traffic.model.RepositoryDayTotals;
import com.kholodilin.repogrowth.traffic.model.RepositoryPeriodTotals;
import com.kholodilin.repogrowth.traffic.model.SnapshotObservation;
import com.kholodilin.repogrowth.traffic.model.StoredTrafficDay;
import com.kholodilin.repogrowth.traffic.model.TrafficDaily;
import com.kholodilin.repogrowth.traffic.model.TrafficTotals;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@RequiredArgsConstructor
@Repository
public class TrafficJdbcRepository {

  private static final RowMapper<TrafficDaily> TRAFFIC_MAPPER =
      (rs, rowNum) ->
          new TrafficDaily(
              rs.getLong("id"),
              rs.getLong("repository_id"),
              rs.getObject("traffic_date", LocalDate.class),
              rs.getInt("views"),
              rs.getInt("unique_visitors"),
              rs.getInt("clones"),
              rs.getInt("unique_cloners"));

  private final JdbcClient jdbcClient;

  public long observedDays(Set<Long> repositoryIds, LocalDate from, LocalDate to) {
    if (repositoryIds.isEmpty() || to.isBefore(from)) return 0;
    return jdbcClient
        .sql(
            """
            SELECT COUNT(*) FROM traffic_daily
            WHERE repository_id IN (:ids) AND traffic_date BETWEEN :from AND :to
            """)
        .param("ids", repositoryIds)
        .param("from", from)
        .param("to", to)
        .query(Long.class)
        .single();
  }

  /** Observed day counts per repository in one query; repositories without rows are absent. */
  public Map<Long, Long> observedDaysByRepository(
      Set<Long> repositoryIds, LocalDate from, LocalDate to) {
    if (repositoryIds.isEmpty() || to.isBefore(from)) return Map.of();
    Map<Long, Long> observed = new HashMap<>();
    jdbcClient
        .sql(
            """
            SELECT repository_id, COUNT(*) AS observed_days FROM traffic_daily
            WHERE repository_id IN (:ids) AND traffic_date BETWEEN :from AND :to
            GROUP BY repository_id
            """)
        .param("ids", repositoryIds)
        .param("from", from)
        .param("to", to)
        .query((rs, rowNum) -> Map.entry(rs.getLong("repository_id"), rs.getLong("observed_days")))
        .list()
        .forEach(entry -> observed.put(entry.getKey(), entry.getValue()));
    return observed;
  }

  /**
   * Per-repository traffic sums in one query. Null bounds are open; repositories without stored
   * days are absent (callers treat them as zero totals).
   */
  public Map<Long, TrafficTotals> totalsByRepository(
      Set<Long> repositoryIds, LocalDate fromInclusive, LocalDate toInclusive) {
    if (repositoryIds.isEmpty()) return Map.of();
    StringBuilder sql =
        new StringBuilder(
            """
            SELECT repository_id,
                   COALESCE(SUM(views), 0) AS views,
                   COALESCE(SUM(unique_visitors), 0) AS unique_visitors,
                   COALESCE(SUM(clones), 0) AS clones,
                   COALESCE(SUM(unique_cloners), 0) AS unique_cloners
            FROM traffic_daily
            WHERE repository_id IN (:ids)
            """);
    if (fromInclusive != null) sql.append(" AND traffic_date >= :fromDate");
    if (toInclusive != null) sql.append(" AND traffic_date <= :toDate");
    sql.append(" GROUP BY repository_id");
    var statement = jdbcClient.sql(sql.toString()).param("ids", repositoryIds);
    if (fromInclusive != null) statement = statement.param("fromDate", fromInclusive);
    if (toInclusive != null) statement = statement.param("toDate", toInclusive);
    Map<Long, TrafficTotals> totals = new HashMap<>();
    statement
        .query((rs, rowNum) ->
            Map.entry(
                rs.getLong("repository_id"),
                new TrafficTotals(
                    rs.getLong("views"),
                    rs.getLong("unique_visitors"),
                    rs.getLong("clones"),
                    rs.getLong("unique_cloners"))))
        .list()
        .forEach(entry -> totals.put(entry.getKey(), entry.getValue()));
    return totals;
  }

  public void upsertDaily(
      long repositoryId,
      LocalDate date,
      int views,
      int uniqueVisitors,
      int clones,
      int uniqueCloners) {
    jdbcClient
        .sql(
            """
            INSERT INTO traffic_daily (
                repository_id, traffic_date, views, unique_visitors, clones, unique_cloners
            ) VALUES (
                :repositoryId, :trafficDate, :views, :uniqueVisitors, :clones, :uniqueCloners
            )
            ON CONFLICT (repository_id, traffic_date) DO UPDATE SET
                views = EXCLUDED.views,
                unique_visitors = EXCLUDED.unique_visitors,
                clones = EXCLUDED.clones,
                unique_cloners = EXCLUDED.unique_cloners,
                updated_at = NOW()
            """)
        .param("repositoryId", repositoryId)
        .param("trafficDate", date)
        .param("views", views)
        .param("uniqueVisitors", uniqueVisitors)
        .param("clones", clones)
        .param("uniqueCloners", uniqueCloners)
        .update();
  }

  /** Partial day merge: null fields leave existing values untouched. */
  public void upsertDailyPartial(
      long repositoryId,
      LocalDate date,
      Long views,
      Long uniqueVisitors,
      Long clones,
      Long uniqueCloners) {
    jdbcClient
        .sql(
            """
            INSERT INTO traffic_daily (repository_id, traffic_date, views, unique_visitors, clones, unique_cloners)
            VALUES (:repositoryId, :trafficDate, :views, :uniqueVisitors, :clones, :uniqueCloners)
            ON CONFLICT (repository_id, traffic_date) DO UPDATE SET
              views = coalesce(EXCLUDED.views, traffic_daily.views),
              unique_visitors = coalesce(EXCLUDED.unique_visitors, traffic_daily.unique_visitors),
              clones = coalesce(EXCLUDED.clones, traffic_daily.clones),
              unique_cloners = coalesce(EXCLUDED.unique_cloners, traffic_daily.unique_cloners),
              updated_at = clock_timestamp()
            """)
        .param("repositoryId", repositoryId)
        .param("trafficDate", date)
        .param("views", views)
        .param("uniqueVisitors", uniqueVisitors)
        .param("clones", clones)
        .param("uniqueCloners", uniqueCloners)
        .update();
  }

  /**
   * A day holds one row per referrer. A repeated collection clears the day first, so the numbers
   * are replaced instead of appended and a plain sum over the table stays meaningful.
   */
  public void deleteReferrerSnapshot(long repositoryId, LocalDate snapshotDate) {
    jdbcClient
        .sql(
            """
            DELETE FROM traffic_referrer_snapshot
            WHERE repository_id = :repositoryId AND snapshot_date = :snapshotDate
            """)
        .param("repositoryId", repositoryId)
        .param("snapshotDate", snapshotDate)
        .update();
  }

  public void deletePathSnapshot(long repositoryId, LocalDate snapshotDate) {
    jdbcClient
        .sql(
            """
            DELETE FROM traffic_path_snapshot
            WHERE repository_id = :repositoryId AND snapshot_date = :snapshotDate
            """)
        .param("repositoryId", repositoryId)
        .param("snapshotDate", snapshotDate)
        .update();
  }

  public void insertReferrers(
      long repositoryId,
      LocalDate snapshotDate,
      Instant snapshotAt,
      String referrer,
      int views,
      int uniqueVisitors) {
    jdbcClient
        .sql(
            """
            INSERT INTO traffic_referrer_snapshot (
                repository_id, snapshot_date, snapshot_at, referrer, views, unique_visitors
            ) VALUES (
                :repositoryId, :snapshotDate, :snapshotAt, :referrer, :views, :uniqueVisitors
            )
            """)
        .param("repositoryId", repositoryId)
        .param("snapshotDate", snapshotDate)
        .param("snapshotAt", SqlTime.ts(snapshotAt))
        .param("referrer", referrer)
        .param("views", views)
        .param("uniqueVisitors", uniqueVisitors)
        .update();
  }

  public void insertPath(
      long repositoryId,
      LocalDate snapshotDate,
      Instant snapshotAt,
      String path,
      String title,
      int views,
      int uniqueVisitors,
      boolean servicePath) {
    jdbcClient
        .sql(
            """
            INSERT INTO traffic_path_snapshot (
                repository_id, snapshot_date, snapshot_at, path, title, views, unique_visitors, service_path
            ) VALUES (
                :repositoryId, :snapshotDate, :snapshotAt, :path, :title, :views, :uniqueVisitors, :servicePath
            )
            """)
        .param("repositoryId", repositoryId)
        .param("snapshotDate", snapshotDate)
        .param("snapshotAt", SqlTime.ts(snapshotAt))
        .param("path", path)
        .param("title", title)
        .param("views", views)
        .param("uniqueVisitors", uniqueVisitors)
        .param("servicePath", servicePath)
        .update();
  }

  public List<TrafficDaily> history(long repositoryId, LocalDate fromInclusive) {
    if (fromInclusive == null) {
      return jdbcClient
          .sql(
              """
              SELECT * FROM traffic_daily
              WHERE repository_id = :repositoryId
              ORDER BY traffic_date
              """)
          .param("repositoryId", repositoryId)
          .query(TRAFFIC_MAPPER)
          .list();
    }
    return jdbcClient
        .sql(
            """
            SELECT * FROM traffic_daily
            WHERE repository_id = :repositoryId AND traffic_date >= :fromDate
            ORDER BY traffic_date
            """)
        .param("repositoryId", repositoryId)
        .param("fromDate", fromInclusive)
        .query(TRAFFIC_MAPPER)
        .list();
  }

  /** Batch history for many repositories in one query. Empty ids yield an empty list. */
  public List<TrafficDaily> historyForRepositories(
      List<Long> repositoryIds, LocalDate fromInclusive) {
    if (repositoryIds == null || repositoryIds.isEmpty()) {
      return List.of();
    }
    if (fromInclusive == null) {
      return jdbcClient
          .sql(
              """
              SELECT * FROM traffic_daily
              WHERE repository_id IN (:repositoryIds)
              ORDER BY traffic_date, repository_id
              """)
          .param("repositoryIds", repositoryIds)
          .query(TRAFFIC_MAPPER)
          .list();
    }
    return jdbcClient
        .sql(
            """
            SELECT * FROM traffic_daily
            WHERE repository_id IN (:repositoryIds) AND traffic_date >= :fromDate
            ORDER BY traffic_date, repository_id
            """)
        .param("repositoryIds", repositoryIds)
        .param("fromDate", fromInclusive)
        .query(TRAFFIC_MAPPER)
        .list();
  }

  public List<StoredTrafficDay> trackedTrafficDays(LocalDate fromInclusive, LocalDate toInclusive) {
    return jdbcClient
        .sql(
            """
            SELECT r.id AS repository_id, t.traffic_date
            FROM traffic_daily t
            JOIN repository r ON r.id = t.repository_id
            WHERE r.tracking_enabled = TRUE
              AND t.traffic_date >= :fromDate
              AND t.traffic_date <= :toDate
            """)
        .param("fromDate", fromInclusive)
        .param("toDate", toInclusive)
        .query((rs, rowNum) ->
            new StoredTrafficDay(
                rs.getLong("repository_id"), rs.getObject("traffic_date", LocalDate.class)))
        .list();
  }

  public List<LatestTrafficDate> latestTrackedTrafficDates() {
    return jdbcClient
        .sql(
            """
            SELECT r.id AS repository_id, MAX(t.traffic_date) AS traffic_date
            FROM repository r
            LEFT JOIN traffic_daily t ON t.repository_id = r.id
            WHERE r.tracking_enabled = TRUE
            GROUP BY r.id
            """)
        .query((rs, rowNum) ->
            new LatestTrafficDate(
                rs.getLong("repository_id"), rs.getObject("traffic_date", LocalDate.class)))
        .list();
  }

  public Optional<LocalDate> latestDate(long repositoryId) {
    return jdbcClient
        .sql(
            """
            SELECT MAX(traffic_date)
            FROM traffic_daily
            WHERE repository_id = :repositoryId
            """)
        .param("repositoryId", repositoryId)
        .query(LocalDate.class)
        .optional()
        .filter(date -> date != null);
  }

  public TrafficTotals totals(long repositoryId, LocalDate fromInclusive) {
    if (fromInclusive == null) {
      return jdbcClient
          .sql(
              """
              SELECT COALESCE(SUM(views), 0) AS views,
                     COALESCE(SUM(unique_visitors), 0) AS unique_visitors,
                     COALESCE(SUM(clones), 0) AS clones,
                     COALESCE(SUM(unique_cloners), 0) AS unique_cloners
              FROM traffic_daily
              WHERE repository_id = :repositoryId
              """)
          .param("repositoryId", repositoryId)
          .query((rs, rowNum) ->
              new TrafficTotals(
                  rs.getLong("views"),
                  rs.getLong("unique_visitors"),
                  rs.getLong("clones"),
                  rs.getLong("unique_cloners")))
          .single();
    }
    return jdbcClient
        .sql(
            """
            SELECT COALESCE(SUM(views), 0) AS views,
                   COALESCE(SUM(unique_visitors), 0) AS unique_visitors,
                   COALESCE(SUM(clones), 0) AS clones,
                   COALESCE(SUM(unique_cloners), 0) AS unique_cloners
            FROM traffic_daily
            WHERE repository_id = :repositoryId AND traffic_date >= :fromDate
            """)
        .param("repositoryId", repositoryId)
        .param("fromDate", fromInclusive)
        .query((rs, rowNum) ->
            new TrafficTotals(
                rs.getLong("views"),
                rs.getLong("unique_visitors"),
                rs.getLong("clones"),
                rs.getLong("unique_cloners")))
        .single();
  }

  public TrafficTotals totalsInRange(
      long repositoryId, LocalDate fromInclusive, LocalDate toInclusive) {
    return jdbcClient
        .sql(
            """
            SELECT COALESCE(SUM(views), 0) AS views,
                   COALESCE(SUM(unique_visitors), 0) AS unique_visitors,
                   COALESCE(SUM(clones), 0) AS clones,
                   COALESCE(SUM(unique_cloners), 0) AS unique_cloners
            FROM traffic_daily
            WHERE repository_id = :repositoryId
              AND traffic_date >= :fromDate
              AND traffic_date <= :toDate
            """)
        .param("repositoryId", repositoryId)
        .param("fromDate", fromInclusive)
        .param("toDate", toInclusive)
        .query((rs, rowNum) ->
            new TrafficTotals(
                rs.getLong("views"),
                rs.getLong("unique_visitors"),
                rs.getLong("clones"),
                rs.getLong("unique_cloners")))
        .single();
  }

  public TrafficTotals portfolioTotals(LocalDate fromInclusive) {
    if (fromInclusive == null) {
      return jdbcClient
          .sql(
              """
              SELECT COALESCE(SUM(t.views), 0) AS views,
                     COALESCE(SUM(t.unique_visitors), 0) AS unique_visitors,
                     COALESCE(SUM(t.clones), 0) AS clones,
                     COALESCE(SUM(t.unique_cloners), 0) AS unique_cloners
              FROM traffic_daily t
              JOIN repository r ON r.id = t.repository_id
              WHERE r.tracking_enabled = TRUE
              """)
          .query((rs, rowNum) ->
              new TrafficTotals(
                  rs.getLong("views"),
                  rs.getLong("unique_visitors"),
                  rs.getLong("clones"),
                  rs.getLong("unique_cloners")))
          .single();
    }
    return jdbcClient
        .sql(
            """
            SELECT COALESCE(SUM(t.views), 0) AS views,
                   COALESCE(SUM(t.unique_visitors), 0) AS unique_visitors,
                   COALESCE(SUM(t.clones), 0) AS clones,
                   COALESCE(SUM(t.unique_cloners), 0) AS unique_cloners
            FROM traffic_daily t
            JOIN repository r ON r.id = t.repository_id
            WHERE r.tracking_enabled = TRUE AND t.traffic_date >= :fromDate
            """)
        .param("fromDate", fromInclusive)
        .query((rs, rowNum) ->
            new TrafficTotals(
                rs.getLong("views"),
                rs.getLong("unique_visitors"),
                rs.getLong("clones"),
                rs.getLong("unique_cloners")))
        .single();
  }

  public TrafficTotals portfolioTotalsInRange(LocalDate fromInclusive, LocalDate toInclusive) {
    return jdbcClient
        .sql(
            """
            SELECT COALESCE(SUM(t.views), 0) AS views,
                   COALESCE(SUM(t.unique_visitors), 0) AS unique_visitors,
                   COALESCE(SUM(t.clones), 0) AS clones,
                   COALESCE(SUM(t.unique_cloners), 0) AS unique_cloners
            FROM traffic_daily t
            JOIN repository r ON r.id = t.repository_id
            WHERE r.tracking_enabled = TRUE
              AND t.traffic_date >= :fromDate
              AND t.traffic_date <= :toDate
            """)
        .param("fromDate", fromInclusive)
        .param("toDate", toInclusive)
        .query((rs, rowNum) ->
            new TrafficTotals(
                rs.getLong("views"),
                rs.getLong("unique_visitors"),
                rs.getLong("clones"),
                rs.getLong("unique_cloners")))
        .single();
  }

  public List<RepositoryPeriodTotals> totalsByTrackedRepository(
      LocalDate fromInclusive, LocalDate toInclusive) {
    return jdbcClient
        .sql(
            """
            SELECT r.id,
                   r.full_name,
                   r.stars,
                   r.forks,
                   r.archived,
                   r.last_commit_at,
                   r.github_pushed_at,
                   COALESCE(SUM(t.views), 0) AS views,
                   COALESCE(SUM(t.unique_visitors), 0) AS unique_visitors,
                   COALESCE(SUM(t.clones), 0) AS clones
            FROM repository r
            LEFT JOIN traffic_daily t
              ON t.repository_id = r.id
             AND t.traffic_date >= :fromDate
             AND t.traffic_date <= :toDate
            WHERE r.tracking_enabled = TRUE
            GROUP BY r.id, r.full_name, r.stars, r.forks, r.archived, r.last_commit_at, r.github_pushed_at
            ORDER BY unique_visitors DESC, r.full_name
            """)
        .param("fromDate", fromInclusive)
        .param("toDate", toInclusive)
        .query((rs, rowNum) ->
            new RepositoryPeriodTotals(
                rs.getLong("id"),
                rs.getString("full_name"),
                rs.getLong("unique_visitors"),
                rs.getLong("views"),
                rs.getLong("clones"),
                rs.getInt("stars"),
                rs.getInt("forks"),
                rs.getBoolean("archived"),
                toInstant(rs.getTimestamp("last_commit_at")),
                toInstant(rs.getTimestamp("github_pushed_at"))))
        .list();
  }

  public List<DailyTotals> dailyPortfolio(LocalDate fromInclusive, LocalDate toInclusive) {
    return jdbcClient
        .sql(
            """
            SELECT t.traffic_date,
                   SUM(t.views) AS views,
                   SUM(t.unique_visitors) AS unique_visitors,
                   SUM(t.clones) AS clones
            FROM traffic_daily t
            JOIN repository r ON r.id = t.repository_id
            WHERE r.tracking_enabled = TRUE
              AND t.traffic_date >= :fromDate
              AND t.traffic_date <= :toDate
            GROUP BY t.traffic_date
            ORDER BY t.traffic_date
            """)
        .param("fromDate", fromInclusive)
        .param("toDate", toInclusive)
        .query((rs, rowNum) ->
            new DailyTotals(
                rs.getObject("traffic_date", LocalDate.class),
                rs.getLong("views"),
                rs.getLong("unique_visitors"),
                rs.getLong("clones")))
        .list();
  }

  public List<RepositoryDayTotals> dailyByRepository(
      LocalDate fromInclusive, LocalDate toInclusive) {
    return jdbcClient
        .sql(
            """
            SELECT t.traffic_date,
                   r.full_name,
                   t.views,
                   t.unique_visitors,
                   t.clones,
                   t.unique_cloners
            FROM traffic_daily t
            JOIN repository r ON r.id = t.repository_id
            WHERE r.tracking_enabled = TRUE
              AND t.traffic_date >= :fromDate
              AND t.traffic_date <= :toDate
            ORDER BY t.traffic_date, r.full_name
            """)
        .param("fromDate", fromInclusive)
        .param("toDate", toInclusive)
        .query((rs, rowNum) ->
            new RepositoryDayTotals(
                rs.getObject("traffic_date", LocalDate.class),
                rs.getString("full_name"),
                rs.getLong("views"),
                rs.getLong("unique_visitors"),
                rs.getLong("clones"),
                rs.getLong("unique_cloners")))
        .list();
  }

  public boolean hasTrackedTraffic() {
    return jdbcClient
        .sql(
            """
            SELECT EXISTS (
                SELECT 1
                FROM traffic_daily t
                JOIN repository r ON r.id = t.repository_id
                WHERE r.tracking_enabled = TRUE
            )
            """)
        .query(Boolean.class)
        .single();
  }

  public Instant latestSavedTrafficAt(Set<Long> repositoryIds) {
    return jdbcClient
        .sql("SELECT MAX(updated_at) FROM traffic_daily WHERE repository_id IN (:repositoryIds)")
        .param("repositoryIds", repositoryIds)
        .query(Instant.class)
        .optional()
        .orElse(null);
  }

  public Optional<LocalDate> earliestTrackedTrafficDate() {
    return jdbcClient
        .sql(
            """
            SELECT MIN(t.traffic_date)
            FROM traffic_daily t
            JOIN repository r ON r.id = t.repository_id
            WHERE r.tracking_enabled = TRUE
            """)
        .query(LocalDate.class)
        .optional();
  }

  public List<SnapshotObservation> referrerSnapshotsForDelta(
      long repositoryId, LocalDate fromInclusive, LocalDate toInclusive) {
    List<SnapshotObservation> observations =
        jdbcClient
            .sql(
                """
                WITH predecessor AS (
                    SELECT MAX(snapshot_date) AS snapshot_date
                    FROM traffic_referrer_snapshot
                    WHERE repository_id = :repositoryId
                      AND snapshot_date < :fromDate
                )
                SELECT s.snapshot_date, s.referrer, s.views, s.unique_visitors
                FROM traffic_referrer_snapshot s
                WHERE s.repository_id = :repositoryId
                  AND (
                      (s.snapshot_date >= :fromDate AND s.snapshot_date <= :toDate)
                      OR s.snapshot_date = (SELECT snapshot_date FROM predecessor)
                  )
                ORDER BY s.snapshot_date, s.referrer
                """)
            .param("repositoryId", repositoryId)
            .param("fromDate", fromInclusive)
            .param("toDate", toInclusive)
            .query((rs, rowNum) ->
                new SnapshotObservation(
                    rs.getObject("snapshot_date", LocalDate.class),
                    rs.getString("referrer"),
                    null,
                    rs.getInt("views"),
                    rs.getInt("unique_visitors")))
            .list();
    return withEmptySnapshots(observations, repositoryId, "REFERRERS", fromInclusive, toInclusive);
  }

  public List<SnapshotObservation> pathSnapshotsForDelta(
      long repositoryId, LocalDate fromInclusive, LocalDate toInclusive, boolean includeService) {
    List<SnapshotObservation> observations =
        jdbcClient
            .sql(
                """
                WITH visible AS (
                    SELECT snapshot_date, path, title, views, unique_visitors
                    FROM traffic_path_snapshot
                    WHERE repository_id = :repositoryId
                      AND (:includeService OR service_path = FALSE)
                ),
                predecessor AS (
                    SELECT MAX(snapshot_date) AS snapshot_date
                    FROM visible
                    WHERE snapshot_date < :fromDate
                )
                SELECT v.snapshot_date, v.path, v.title, v.views, v.unique_visitors
                FROM visible v
                WHERE (v.snapshot_date >= :fromDate AND v.snapshot_date <= :toDate)
                   OR v.snapshot_date = (SELECT snapshot_date FROM predecessor)
                ORDER BY v.snapshot_date, v.path
                """)
            .param("repositoryId", repositoryId)
            .param("fromDate", fromInclusive)
            .param("toDate", toInclusive)
            .param("includeService", includeService)
            .query((rs, rowNum) ->
                new SnapshotObservation(
                    rs.getObject("snapshot_date", LocalDate.class),
                    rs.getString("path"),
                    rs.getString("title"),
                    rs.getInt("views"),
                    rs.getInt("unique_visitors")))
            .list();
    return withEmptySnapshots(
        observations, repositoryId, "POPULAR_PATHS", fromInclusive, toInclusive);
  }

  public Optional<LocalDate> earliestPathSnapshotDate(long repositoryId, boolean includeService) {
    return jdbcClient
        .sql(
            """
            SELECT MIN(snapshot_date)
            FROM traffic_path_snapshot
            WHERE repository_id = :repositoryId
              AND (:includeService OR service_path = FALSE)
            """)
        .param("repositoryId", repositoryId)
        .param("includeService", includeService)
        .query(LocalDate.class)
        .optional();
  }

  public Optional<LocalDate> earliestReferrerSnapshotDate(long repositoryId) {
    return jdbcClient
        .sql(
            """
            SELECT MIN(snapshot_date)
            FROM traffic_referrer_snapshot
            WHERE repository_id = :repositoryId
            """)
        .param("repositoryId", repositoryId)
        .query(LocalDate.class)
        .optional()
        .filter(date -> date != null);
  }

  /**
   * The cards mirror the GitHub traffic page, so they show the newest stored snapshot as is instead
   * of anything aggregated over the selected period.
   */
  public ReferrerSnapshot latestReferrerSnapshot(long repositoryId) {
    List<TimedReferrer> rows =
        jdbcClient
            .sql(
                """
                WITH latest AS (
                    SELECT MAX(snapshot_date) AS snapshot_date FROM (SELECT snapshot_date FROM traffic_referrer_snapshot WHERE repository_id=:repositoryId UNION ALL SELECT business_date FROM collector_snapshot_header WHERE repository_id=:repositoryId AND family='REFERRERS') dates
                )
                SELECT s.snapshot_at, s.referrer, s.views, s.unique_visitors
                FROM traffic_referrer_snapshot s
                JOIN latest l ON l.snapshot_date = s.snapshot_date
                WHERE s.repository_id = :repositoryId
                ORDER BY s.unique_visitors DESC, s.views DESC, s.referrer
                """)
            .param("repositoryId", repositoryId)
            .query((rs, rowNum) ->
                new TimedReferrer(
                    toInstant(rs.getTimestamp("snapshot_at")),
                    new ReferrerRow(
                        rs.getString("referrer"),
                        rs.getInt("views"),
                        rs.getInt("unique_visitors"))))
            .list();
    return new ReferrerSnapshot(
        rows.isEmpty() ? latestHeader(repositoryId, "REFERRERS") : rows.getFirst().snapshotAt(),
        rows.stream().map(TimedReferrer::row).toList());
  }

  public PathSnapshot latestPathSnapshot(long repositoryId, boolean includeService) {
    List<TimedPath> rows =
        jdbcClient
            .sql(
                """
                WITH visible AS (
                    SELECT snapshot_date, snapshot_at, path, title, views, unique_visitors, service_path
                    FROM traffic_path_snapshot
                    WHERE repository_id = :repositoryId
                      AND (:includeService OR service_path = FALSE)
                ),
                latest AS (
                    SELECT MAX(snapshot_date) AS snapshot_date FROM (SELECT snapshot_date FROM visible UNION ALL SELECT business_date FROM collector_snapshot_header WHERE repository_id=:repositoryId AND family='POPULAR_PATHS') dates
                )
                SELECT v.snapshot_at, v.path, v.title, v.views, v.unique_visitors, v.service_path
                FROM visible v
                JOIN latest l ON l.snapshot_date = v.snapshot_date
                ORDER BY v.unique_visitors DESC, v.views DESC, v.path
                """)
            .param("repositoryId", repositoryId)
            .param("includeService", includeService)
            .query((rs, rowNum) ->
                new TimedPath(
                    toInstant(rs.getTimestamp("snapshot_at")),
                    new PathRow(
                        rs.getString("path"),
                        rs.getString("title"),
                        rs.getInt("views"),
                        rs.getInt("unique_visitors"),
                        rs.getBoolean("service_path"))))
            .list();
    return new PathSnapshot(
        rows.isEmpty() ? latestHeader(repositoryId, "POPULAR_PATHS") : rows.getFirst().snapshotAt(),
        rows.stream().map(TimedPath::row).toList());
  }

  private Instant latestHeader(long repositoryId, String family) {
    return jdbcClient
        .sql(
            "SELECT observed_at FROM collector_snapshot_header WHERE repository_id=:id AND family=:family ORDER BY business_date DESC LIMIT 1")
        .param("id", repositoryId)
        .param("family", family)
        .query((rs, n) -> rs.getTimestamp(1).toInstant())
        .optional()
        .orElse(null);
  }

  private List<SnapshotObservation> withEmptySnapshots(
      List<SnapshotObservation> rows,
      long repositoryId,
      String family,
      LocalDate from,
      LocalDate to) {
    List<SnapshotObservation> result = new ArrayList<>(rows);
    var dates =
        jdbcClient
            .sql(
                "SELECT business_date FROM collector_snapshot_header WHERE repository_id=:id AND family=:family AND business_date<=:toDate AND (business_date>=:fromDate OR business_date=(SELECT max(business_date) FROM collector_snapshot_header WHERE repository_id=:id AND family=:family AND business_date<:fromDate))")
            .param("id", repositoryId)
            .param("family", family)
            .param("fromDate", from)
            .param("toDate", to)
            .query(LocalDate.class)
            .list();
    for (var date : dates)
      if (result.stream().noneMatch(row -> row.snapshotDate().equals(date)))
        result.add(new SnapshotObservation(date, null, null, 0, 0));
    return result;
  }

  private record TimedReferrer(Instant snapshotAt, ReferrerRow row) {}

  private record TimedPath(Instant snapshotAt, PathRow row) {}

  private static Instant toInstant(Timestamp timestamp) {
    return timestamp == null ? null : timestamp.toInstant();
  }
}

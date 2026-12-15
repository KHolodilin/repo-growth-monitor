package com.kholodilin.repogrowth.search.repository;

import com.kholodilin.repogrowth.common.util.SqlTime;
import com.kholodilin.repogrowth.search.model.SearchRun;
import com.kholodilin.repogrowth.search.model.SearchRunStatus;
import com.kholodilin.repogrowth.search.model.SuccessfulRank;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@RequiredArgsConstructor
@Repository
public class SearchRunJdbcRepository {

  static final RowMapper<SearchRun> MAPPER =
      (rs, rowNum) ->
          new SearchRun(
              rs.getLong("id"),
              rs.getLong("search_query_id"),
              rs.getLong("repository_id"),
              rs.getObject("business_date", LocalDate.class),
              SearchRunStatus.valueOf(rs.getString("status")),
              rs.getInt("attempt"),
              toInstant(rs.getTimestamp("next_attempt_at")),
              rs.getString("locked_by"),
              toInstant(rs.getTimestamp("locked_until")),
              toInstant(rs.getTimestamp("started_at")),
              toInstant(rs.getTimestamp("completed_at")),
              toInstant(rs.getTimestamp("snapshot_at")),
              (Integer) rs.getObject("total_count"),
              (Integer) rs.getObject("tracked_repository_position"),
              rs.getString("enrichment_status"),
              rs.getString("sort_mode"),
              rs.getString("error_code"),
              rs.getString("error_message"));

  private final JdbcClient jdbcClient;

  public void insertIgnore(long searchQueryId, long repositoryId, LocalDate businessDate) {
    jdbcClient
        .sql(
            """
            INSERT INTO search_run (search_query_id, repository_id, business_date, status)
            VALUES (:searchQueryId, :repositoryId, :businessDate, 'READY')
            ON CONFLICT (search_query_id, business_date) DO NOTHING
            """)
        .param("searchQueryId", searchQueryId)
        .param("repositoryId", repositoryId)
        .param("businessDate", businessDate)
        .update();
  }

  /**
   * Records every past day an enabled query never got a run for. Today is left alone because its
   * run may still be waiting in the queue. {@code claim} only picks up READY, RETRY and stale
   * RUNNING, so these rows never reach a worker.
   */
  public int markMissedDays(LocalDate businessDate, int lookbackDays) {
    return jdbcClient
        .sql(
            """
            INSERT INTO search_run (search_query_id, repository_id, business_date, status)
            SELECT q.id, q.repository_id, day::date, 'MISSED'
            FROM search_query q
            JOIN repository r ON r.id = q.repository_id
            CROSS JOIN LATERAL generate_series(
                    GREATEST(q.created_at::date, :fromDate),
                    :businessDate - 1,
                    INTERVAL '1 day') day
            WHERE q.enabled = TRUE
              AND r.account_accessible = TRUE
            ON CONFLICT (search_query_id, business_date) DO NOTHING
            """)
        .param("fromDate", businessDate.minusDays(lookbackDays))
        .param("businessDate", businessDate)
        .update();
  }

  public Optional<SearchRun> find(long searchQueryId, LocalDate businessDate) {
    return jdbcClient
        .sql(
            """
            SELECT * FROM search_run
            WHERE search_query_id = :searchQueryId AND business_date = :businessDate
            """)
        .param("searchQueryId", searchQueryId)
        .param("businessDate", businessDate)
        .query(MAPPER)
        .optional();
  }

  public Optional<SearchRun> findById(long id) {
    return jdbcClient
        .sql("SELECT * FROM search_run WHERE id = :id")
        .param("id", id)
        .query(MAPPER)
        .optional();
  }

  public Optional<SearchRun> claim(String workerId, Duration lease) {
    return jdbcClient
        .sql(
            """
            WITH candidate AS (
                SELECT id
                FROM search_run
                WHERE (
                    status IN ('READY', 'RETRY')
                    OR (status = 'RUNNING' AND locked_until < NOW())
                )
                  AND (next_attempt_at IS NULL OR next_attempt_at <= NOW())
                  AND (locked_until IS NULL OR locked_until < NOW())
                ORDER BY created_at
                FOR UPDATE SKIP LOCKED
                LIMIT 1
            )
            UPDATE search_run j
            SET status = 'RUNNING',
                locked_by = :workerId,
                locked_until = NOW() + make_interval(secs => :leaseSeconds),
                started_at = NOW(),
                attempt = attempt + 1,
                updated_at = NOW()
            FROM candidate
            WHERE j.id = candidate.id
            RETURNING j.*
            """)
        .param("workerId", workerId)
        .param("leaseSeconds", lease.toSeconds())
        .query(MAPPER)
        .optional();
  }

  public void releaseClaim(long id, SearchRunStatus status) {
    jdbcClient
        .sql(
            """
            UPDATE search_run
            SET status = :status,
                locked_by = NULL,
                locked_until = NULL,
                started_at = NULL,
                attempt = GREATEST(attempt - 1, 0),
                next_attempt_at = NOW() + INTERVAL '5 seconds',
                updated_at = NOW()
            WHERE id = :id
            """)
        .param("status", status.name())
        .param("id", id)
        .update();
  }

  public void markSuccess(long id, Integer totalCount, Integer position) {
    markSuccess(id, totalCount, position, "stars");
  }

  public void markSuccess(long id, Integer totalCount, Integer position, String sortMode) {
    jdbcClient
        .sql(
            """
            UPDATE search_run
            SET status = 'SUCCESS',
                locked_by = NULL,
                locked_until = NULL,
                completed_at = NOW(),
                snapshot_at = NOW(),
                total_count = :totalCount,
                tracked_repository_position = :position,
                sort_mode = :sortMode,
                error_code = NULL,
                error_message = NULL,
                updated_at = NOW()
            WHERE id = :id
            """)
        .param("id", id)
        .param("totalCount", totalCount)
        .param("position", position)
        .param("sortMode", sortMode == null || sortMode.isBlank() ? "stars" : sortMode)
        .update();
  }

  public void markEnrichment(long id, String enrichmentStatus) {
    jdbcClient
        .sql(
            """
            UPDATE search_run
            SET enrichment_status = :enrichmentStatus,
                updated_at = NOW()
            WHERE id = :id
            """)
        .param("id", id)
        .param("enrichmentStatus", enrichmentStatus)
        .update();
  }

  public void requeueCompleted(long id) {
    jdbcClient
        .sql(
            """
            UPDATE search_run
            SET status = 'READY',
                locked_by = NULL,
                locked_until = NULL,
                next_attempt_at = NOW(),
                attempt = 0,
                updated_at = NOW()
            WHERE id = :id
              AND status IN ('SUCCESS', 'FAILED')
            """)
        .param("id", id)
        .update();
  }

  public void markRetry(long id, Instant nextAttemptAt, String errorCode, String errorMessage) {
    jdbcClient
        .sql(
            """
            UPDATE search_run
            SET status = 'RETRY',
                locked_by = NULL,
                locked_until = NULL,
                next_attempt_at = :nextAttemptAt,
                error_code = :errorCode,
                error_message = :errorMessage,
                updated_at = NOW()
            WHERE id = :id
            """)
        .param("id", id)
        .param("nextAttemptAt", SqlTime.ts(nextAttemptAt))
        .param("errorCode", errorCode)
        .param("errorMessage", truncate(errorMessage))
        .update();
  }

  public void markFailed(long id, String errorCode, String errorMessage) {
    jdbcClient
        .sql(
            """
            UPDATE search_run
            SET status = 'FAILED',
                locked_by = NULL,
                locked_until = NULL,
                completed_at = NOW(),
                error_code = :errorCode,
                error_message = :errorMessage,
                updated_at = NOW()
            WHERE id = :id
            """)
        .param("id", id)
        .param("errorCode", errorCode)
        .param("errorMessage", truncate(errorMessage))
        .update();
  }

  public void updateSnapshotScope(long id, Instant observedAt, boolean publicScopeVerified) {
    jdbcClient
        .sql(
            """
            UPDATE search_run
            SET snapshot_at = :observedAt,
                completed_at = :observedAt,
                public_scope_verified = :publicScopeVerified
            WHERE id = :id
            """)
        .param("id", id)
        .param("observedAt", SqlTime.ts(observedAt))
        .param("publicScopeVerified", publicScopeVerified)
        .update();
  }

  public void upsertFailed(
      long searchQueryId,
      long repositoryId,
      LocalDate businessDate,
      String errorCode,
      String errorMessage) {
    jdbcClient
        .sql(
            """
            INSERT INTO search_run(
                search_query_id,repository_id,business_date,status,error_code,error_message,completed_at)
            VALUES (:searchQueryId,:repositoryId,:businessDate,'FAILED',:errorCode,:errorMessage,clock_timestamp())
            ON CONFLICT(search_query_id,business_date) DO UPDATE SET
                status='FAILED',
                error_code=excluded.error_code,
                error_message=excluded.error_message,
                completed_at=excluded.completed_at
            """)
        .param("searchQueryId", searchQueryId)
        .param("repositoryId", repositoryId)
        .param("businessDate", businessDate)
        .param("errorCode", errorCode)
        .param("errorMessage", errorMessage)
        .update();
  }

  /**
   * Runs that already stored a snapshot, oldest first. A run queued for another attempt keeps its
   * snapshot, so a re-run of today does not remove today from the series.
   */
  public List<SearchRun> snapshots(long searchQueryId) {
    return jdbcClient
        .sql(
            """
            SELECT * FROM search_run
            WHERE search_query_id = :searchQueryId
              AND snapshot_at IS NOT NULL
            ORDER BY business_date
            """)
        .param("searchQueryId", searchQueryId)
        .query(MAPPER)
        .list();
  }

  public Optional<SearchRun> previousSnapshot(long searchQueryId, LocalDate before) {
    return previousSnapshot(searchQueryId, before, null);
  }

  /**
   * Previous snapshot with the same GitHub sort mode; mixed Best Match/Stars deltas are not
   * comparable.
   */
  public Optional<SearchRun> previousSnapshot(
      long searchQueryId, LocalDate before, String sortMode) {
    String mode = sortMode == null || sortMode.isBlank() ? null : sortMode;
    return jdbcClient
        .sql(
            """
            SELECT * FROM search_run
            WHERE search_query_id = :searchQueryId
              AND snapshot_at IS NOT NULL
              AND business_date < :before
              AND (:sortMode::text IS NULL OR sort_mode = :sortMode)
            ORDER BY business_date DESC
            LIMIT 1
            """)
        .param("searchQueryId", searchQueryId)
        .param("before", before)
        .param("sortMode", mode)
        .query(MAPPER)
        .optional();
  }

  /**
   * MISSED is excluded so a gap in the collection never becomes the status shown on the query card.
   */
  public Optional<SearchRun> latest(long searchQueryId) {
    return jdbcClient
        .sql(
            """
            SELECT * FROM search_run
            WHERE search_query_id = :searchQueryId
              AND status <> 'MISSED'
            ORDER BY business_date DESC, id DESC
            LIMIT 1
            """)
        .param("searchQueryId", searchQueryId)
        .query(MAPPER)
        .optional();
  }

  public List<LocalDate> missedDates(long searchQueryId) {
    return jdbcClient
        .sql(
            """
            SELECT business_date FROM search_run
            WHERE search_query_id = :searchQueryId AND status = 'MISSED'
            ORDER BY business_date
            """)
        .param("searchQueryId", searchQueryId)
        .query(LocalDate.class)
        .list();
  }

  public Optional<SearchRun> latestSnapshot(long searchQueryId) {
    return jdbcClient
        .sql(
            """
            SELECT * FROM search_run
            WHERE search_query_id = :searchQueryId AND snapshot_at IS NOT NULL
            ORDER BY business_date DESC
            LIMIT 1
            """)
        .param("searchQueryId", searchQueryId)
        .query(MAPPER)
        .optional();
  }

  public List<LocalDate> snapshotDates(long searchQueryId) {
    return jdbcClient
        .sql(
            """
            SELECT business_date
            FROM search_run
            WHERE search_query_id = :searchQueryId
              AND snapshot_at IS NOT NULL
            ORDER BY business_date
            """)
        .param("searchQueryId", searchQueryId)
        .query((rs, rowNum) -> rs.getObject("business_date", LocalDate.class))
        .list();
  }

  /**
   * Last successful tracked-position observation. Empty means no prior SUCCESS row; a present value
   * with {@code null} position means known absence from the top.
   */
  public Optional<LastTrackedPosition> latestSuccessfulTrackedPosition(
      long searchQueryId, long repositoryId) {
    return jdbcClient
        .sql(
            """
            SELECT tracked_repository_position
            FROM search_run
            WHERE search_query_id = :searchQueryId
              AND repository_id = :repositoryId
              AND status = 'SUCCESS'
            ORDER BY business_date DESC, id DESC
            LIMIT 1
            """)
        .param("searchQueryId", searchQueryId)
        .param("repositoryId", repositoryId)
        .query((rs, rowNum) ->
            new LastTrackedPosition((Integer) rs.getObject("tracked_repository_position")))
        .optional();
  }

  /** Nullable tracked position from a prior SUCCESS search run. */
  public record LastTrackedPosition(Integer position) {}

  public List<SuccessfulRank> successfulPositions(LocalDate to) {
    return jdbcClient
        .sql(
            """
            SELECT r.id AS repository_id,
                   r.full_name,
                   q.name AS query_name,
                   run.business_date,
                   run.tracked_repository_position AS tracked_position
            FROM search_run run
            JOIN search_query q ON q.id = run.search_query_id
            JOIN repository r ON r.id = run.repository_id
            WHERE r.tracking_enabled = TRUE
              AND run.status = 'SUCCESS'
              AND run.tracked_repository_position IS NOT NULL
              AND run.business_date <= :to
            ORDER BY run.business_date, run.id
            """)
        .param("to", to)
        .query((rs, rowNum) ->
            new SuccessfulRank(
                rs.getLong("repository_id"),
                rs.getString("full_name"),
                rs.getString("query_name"),
                rs.getObject("business_date", LocalDate.class),
                rs.getInt("tracked_position")))
        .list();
  }

  public int countByStatus(SearchRunStatus status) {
    return jdbcClient
        .sql("SELECT COUNT(*) FROM search_run WHERE status = :status")
        .param("status", status.name())
        .query(Integer.class)
        .single();
  }

  private static Instant toInstant(Timestamp timestamp) {
    return timestamp == null ? null : timestamp.toInstant();
  }

  private static String truncate(String message) {
    if (message == null) {
      return null;
    }
    return message.length() > 2000 ? message.substring(0, 2000) : message;
  }
}

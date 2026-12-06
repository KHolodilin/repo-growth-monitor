package com.kholodilin.repogrowth.traffic.repository;

import com.kholodilin.repogrowth.common.repository.SqlTime;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJob;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJobStatus;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionRun;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Read-only access to collection run/job rows for traffic-gap and last-collection projections.
 * Collection owns these tables and their writes; traffic never mutates them.
 */
@Repository
public class TrafficCollectionReadJdbcRepository {

  private static final RowMapper<TrafficCollectionRun> RUN_MAPPER =
      (rs, rowNum) ->
          new TrafficCollectionRun(
              rs.getLong("id"),
              rs.getLong("repository_id"),
              rs.getObject("business_date", LocalDate.class),
              rs.getString("status"),
              rs.getInt("planned_jobs"),
              rs.getInt("successful_jobs"),
              rs.getInt("failed_jobs"),
              SqlTime.instant(rs.getTimestamp("created_at")),
              SqlTime.instant(rs.getTimestamp("completed_at")));

  private static final RowMapper<TrafficCollectionJob> JOB_MAPPER =
      (rs, rowNum) ->
          new TrafficCollectionJob(
              rs.getLong("id"),
              rs.getLong("collection_run_id"),
              rs.getLong("repository_id"),
              rs.getString("job_type"),
              TrafficCollectionJobStatus.valueOf(rs.getString("status")),
              rs.getInt("attempt"),
              SqlTime.instant(rs.getTimestamp("started_at")),
              SqlTime.instant(rs.getTimestamp("completed_at")),
              rs.getString("error_code"),
              rs.getString("error_message"));

  private final JdbcClient jdbcClient;

  public TrafficCollectionReadJdbcRepository(JdbcClient jdbcClient) {
    this.jdbcClient = jdbcClient;
  }

  public Optional<TrafficCollectionRun> find(long repositoryId, LocalDate businessDate) {
    return jdbcClient
        .sql(
            """
            SELECT * FROM collection_run
            WHERE repository_id = :repositoryId AND business_date = :businessDate
            """)
        .param("repositoryId", repositoryId)
        .param("businessDate", businessDate)
        .query(RUN_MAPPER)
        .optional();
  }

  public Optional<TrafficCollectionRun> latestForRepository(long repositoryId) {
    return jdbcClient
        .sql(
            """
            SELECT * FROM collection_run
            WHERE repository_id = :repositoryId
            ORDER BY business_date DESC, created_at DESC
            LIMIT 1
            """)
        .param("repositoryId", repositoryId)
        .query(RUN_MAPPER)
        .optional();
  }

  public List<TrafficCollectionJob> findByRun(long runId) {
    return jdbcClient
        .sql("SELECT * FROM collection_job WHERE collection_run_id = :runId ORDER BY job_type")
        .param("runId", runId)
        .query(JOB_MAPPER)
        .list();
  }
}

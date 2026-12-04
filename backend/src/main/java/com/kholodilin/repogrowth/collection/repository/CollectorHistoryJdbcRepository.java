package com.kholodilin.repogrowth.collection.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Persistence for collector snapshot headers, history mapping, and legacy run/job rows. */
@Repository
public class CollectorHistoryJdbcRepository {

  private final JdbcTemplate jdbc;

  public CollectorHistoryJdbcRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public void upsertSnapshotHeader(
      long repositoryId, String family, LocalDate businessDate, Instant observedAt) {
    jdbc.update(
        "INSERT INTO collector_snapshot_header VALUES (?,?,?,?) ON CONFLICT(repository_id,family,business_date) DO UPDATE SET observed_at=excluded.observed_at",
        repositoryId,
        family,
        businessDate,
        Timestamp.from(observedAt));
  }

  public void insertHistoryMapping(long taskId, String jobType, long runId) {
    jdbc.update(
        "INSERT INTO collection_history_mapping VALUES (?,?,?) ON CONFLICT(task_id) DO NOTHING",
        taskId,
        jobType,
        runId);
  }

  public String targetKeyForTask(long taskId) {
    return jdbc.queryForObject(
        "SELECT target_key FROM collection_task WHERE id=?", String.class, taskId);
  }

  public long ensureLegacyRun(long repositoryId, LocalDate businessDate) {
    return jdbc.queryForObject(
        "INSERT INTO collection_run(repository_id,business_date,status,planned_jobs) VALUES (?,?,'RUNNING',5) ON CONFLICT(repository_id,business_date) DO UPDATE SET planned_jobs=greatest(collection_run.planned_jobs,5) RETURNING id",
        Long.class,
        repositoryId,
        businessDate);
  }

  public void upsertLegacyJob(
      long runId,
      long repositoryId,
      String jobType,
      LocalDate businessDate,
      String status,
      String errorCode,
      String errorMessage) {
    jdbc.update(
        "INSERT INTO collection_job(collection_run_id,repository_id,job_type,business_date,status,completed_at,error_code,error_message) VALUES (?,?,?,?,?,clock_timestamp(),?,?) ON CONFLICT(repository_id,business_date,job_type) DO UPDATE SET status=excluded.status,completed_at=excluded.completed_at,error_code=excluded.error_code,error_message=excluded.error_message",
        runId,
        repositoryId,
        jobType,
        businessDate,
        status,
        errorCode,
        errorMessage);
  }

  public void refreshLegacyRun(long runId) {
    jdbc.update(
        "UPDATE collection_run r SET successful_jobs=(SELECT count(*) FROM collection_job j WHERE j.collection_run_id=r.id AND j.status='SUCCESS'),failed_jobs=(SELECT count(*) FROM collection_job j WHERE j.collection_run_id=r.id AND j.status='FAILED'),status=CASE WHEN (SELECT count(*) FROM collection_job j WHERE j.collection_run_id=r.id AND j.status IN ('SUCCESS','FAILED'))>=r.planned_jobs THEN CASE WHEN EXISTS(SELECT 1 FROM collection_job j WHERE j.collection_run_id=r.id AND j.status='FAILED') THEN 'PARTIAL' ELSE 'SUCCESS' END ELSE 'RUNNING' END,completed_at=CASE WHEN (SELECT count(*) FROM collection_job j WHERE j.collection_run_id=r.id AND j.status IN ('SUCCESS','FAILED'))>=r.planned_jobs THEN clock_timestamp() ELSE NULL END WHERE id=?",
        runId);
  }

  /** Task identity used to map orchestration failures onto legacy collection_job rows. */
  public Optional<Map<String, Object>> legacyTaskContext(long taskId) {
    List<Map<String, Object>> rows =
        jdbc.query(
            """
            SELECT t.repository_id, t.task_type, r.business_date
            FROM collection_task t
            JOIN collection_request r ON r.id = t.request_id
            WHERE t.id = ?
            """,
            (rs, rowNum) -> {
              Map<String, Object> row = new LinkedHashMap<>();
              row.put("repository_id", rs.getObject("repository_id"));
              row.put("task_type", rs.getString("task_type"));
              row.put("business_date", rs.getObject("business_date", LocalDate.class));
              return row;
            },
            taskId);
    return rows.stream().findFirst();
  }

  /**
   * RUNNING legacy runs whose repository has no open orchestration tasks left. Grace avoids racing
   * a brand-new Collect that has not yet inserted tasks in another transaction.
   */
  public List<Map<String, Object>> orphanRunningRuns(long minimumAgeMillis) {
    return jdbc.query(
        """
        SELECT cr.id, cr.repository_id, cr.business_date
        FROM collection_run cr
        WHERE cr.status = 'RUNNING'
          AND cr.created_at < clock_timestamp() - make_interval(secs => ? / 1000.0)
          AND NOT EXISTS (
            SELECT 1
            FROM collection_task t
            WHERE t.repository_id = cr.repository_id
              AND t.state IN ('READY', 'ACCEPTED', 'RUNNING', 'RETRY')
          )
        ORDER BY cr.id
        """,
        (rs, rowNum) -> {
          Map<String, Object> row = new LinkedHashMap<>();
          row.put("id", rs.getLong("id"));
          row.put("repository_id", rs.getLong("repository_id"));
          row.put("business_date", rs.getObject("business_date", LocalDate.class));
          return row;
        },
        minimumAgeMillis);
  }

  /**
   * Insert FAILED only when this job type is still absent for the run (never overwrite SUCCESS).
   */
  public void insertFailedLegacyJobIfAbsent(
      long runId,
      long repositoryId,
      String jobType,
      LocalDate businessDate,
      String errorCode,
      String errorMessage) {
    jdbc.update(
        """
        INSERT INTO collection_job(
          collection_run_id, repository_id, job_type, business_date, status, completed_at,
          error_code, error_message)
        SELECT ?, ?, ?, ?, 'FAILED', clock_timestamp(), ?, ?
        WHERE NOT EXISTS (
          SELECT 1 FROM collection_job j
          WHERE j.repository_id = ? AND j.business_date = ? AND j.job_type = ?
        )
        """,
        runId,
        repositoryId,
        jobType,
        businessDate,
        errorCode,
        errorMessage,
        repositoryId,
        businessDate,
        jobType);
  }
}

package com.kholodilin.repogrowth.collection.repository;

import com.kholodilin.repogrowth.collection.model.ActiveCollectionRequestRef;
import com.kholodilin.repogrowth.collection.model.ActiveRequestScheduleRow;
import com.kholodilin.repogrowth.collection.model.CancellableSearchTaskRow;
import com.kholodilin.repogrowth.collection.model.CollectionRequestCommandBinding;
import com.kholodilin.repogrowth.collection.model.CollectorResultReceiptRow;
import com.kholodilin.repogrowth.collection.model.IngestionCollectionTaskRow;
import com.kholodilin.repogrowth.collection.model.LegacyTaskFailureContext;
import com.kholodilin.repogrowth.collection.model.LockedAttemptDispatch;
import com.kholodilin.repogrowth.collection.model.LockedTaskAttemptRef;
import com.kholodilin.repogrowth.collection.model.OrphanLegacyRunRow;
import com.kholodilin.repogrowth.collection.model.ReconciliationAttemptRow;
import com.kholodilin.repogrowth.collection.model.RecoveryActiveTaskRow;
import com.kholodilin.repogrowth.collection.model.RecoveryAttemptDispatchRow;
import com.kholodilin.repogrowth.common.util.SqlTime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;

/** Typed row mappers for collection orchestration JDBC reads. */
final class CollectionOrchestrationRowMappers {

  private CollectionOrchestrationRowMappers() {}

  static final RowMapper<IngestionCollectionTaskRow> INGESTION_TASK =
      (rs, rowNum) ->
          new IngestionCollectionTaskRow(
              rs.getLong("id"),
              rs.getLong("request_id"),
              rs.getObject("public_id", UUID.class),
              (Long) rs.getObject("repository_id"),
              rs.getObject("current_attempt_id", UUID.class),
              rs.getString("state"),
              rs.getString("target_key"),
              jsonText(rs, "configuration_snapshot"));

  static final RowMapper<LockedAttemptDispatch> LOCKED_ATTEMPT_DISPATCH =
      (rs, rowNum) ->
          new LockedAttemptDispatch(
              rs.getObject("public_id", UUID.class),
              rs.getLong("node_id"),
              rs.getString("node_key"),
              rs.getObject("collector_job_id", UUID.class),
              jsonText(rs, "payload"));

  static final RowMapper<CollectorResultReceiptRow> RESULT_RECEIPT =
      (rs, rowNum) ->
          new CollectorResultReceiptRow(
              rs.getObject("event_id", UUID.class),
              rs.getObject("attempt_id", UUID.class),
              rs.getString("payload_hash"),
              rs.getString("outcome"));

  static final RowMapper<ReconciliationAttemptRow> RECONCILIATION_ATTEMPT =
      (rs, rowNum) ->
          new ReconciliationAttemptRow(
              rs.getObject("public_id", UUID.class),
              rs.getObject("job_id", UUID.class),
              rs.getObject("collector_job_id", UUID.class),
              rs.getString("node_key"),
              rs.getString("pool"),
              rs.getString("endpoint"),
              SqlTime.instant(rs.getTimestamp("deadline_at")),
              rs.getString("last_collector_state"),
              rs.getString("dispatch_state"));

  static final RowMapper<RecoveryActiveTaskRow> RECOVERY_ACTIVE_TASK =
      (rs, rowNum) ->
          new RecoveryActiveTaskRow(
              rs.getLong("id"),
              rs.getLong("request_id"),
              rs.getObject("current_attempt_id", UUID.class),
              rs.getString("state"),
              (Long) rs.getObject("repository_id"),
              rs.getObject("authorization_context", UUID.class));

  static final RowMapper<RecoveryAttemptDispatchRow> RECOVERY_ATTEMPT_DISPATCH =
      (rs, rowNum) ->
          new RecoveryAttemptDispatchRow(
              rs.getString("state"),
              SqlTime.instant(rs.getTimestamp("assigned_at")),
              rs.getInt("attempt_no"),
              rs.getString("pool"),
              rs.getString("node_key"),
              jsonText(rs, "payload"));

  static final RowMapper<ActiveCollectionRequestRef> ACTIVE_CREDENTIAL_DISCOVERY =
      (rs, rowNum) ->
          new ActiveCollectionRequestRef(rs.getLong("id"), rs.getObject("public_id", UUID.class));

  static final RowMapper<ActiveRequestScheduleRow> ACTIVE_REQUEST_SCHEDULE =
      (rs, rowNum) ->
          new ActiveRequestScheduleRow(
              rs.getLong("id"), rs.getObject("business_date", LocalDate.class));

  static final RowMapper<CancellableSearchTaskRow> CANCELLABLE_SEARCH_TASK =
      (rs, rowNum) ->
          new CancellableSearchTaskRow(
              rs.getLong("id"), rs.getObject("current_attempt_id", UUID.class));

  static final RowMapper<LegacyTaskFailureContext> LEGACY_TASK_FAILURE_CONTEXT =
      (rs, rowNum) ->
          new LegacyTaskFailureContext(
              (Long) rs.getObject("repository_id"),
              rs.getString("task_type"),
              rs.getObject("business_date", LocalDate.class));

  static final RowMapper<OrphanLegacyRunRow> ORPHAN_LEGACY_RUN =
      (rs, rowNum) ->
          new OrphanLegacyRunRow(
              rs.getLong("id"),
              rs.getLong("repository_id"),
              rs.getObject("business_date", LocalDate.class));

  static final RowMapper<CollectionRequestCommandBinding> COMMAND_BINDING =
      (rs, rowNum) ->
          new CollectionRequestCommandBinding(
              rs.getLong("repository_id"),
              rs.getLong("request_id"),
              rs.getObject("public_id", UUID.class),
              rs.getBoolean("coalesced"));

  static final RowMapper<LockedTaskAttemptRef> LOCKED_TASK_ATTEMPT_REF =
      (rs, rowNum) ->
          new LockedTaskAttemptRef(
              rs.getLong("id"),
              rs.getObject("current_attempt_id", UUID.class),
              rs.getString("state"));

  private static String jsonText(ResultSet rs, String column) throws SQLException {
    Object raw = rs.getObject(column);
    return raw == null ? null : raw.toString();
  }
}

package com.kholodilin.repogrowth.collection.repository;

import com.kholodilin.repogrowth.collection.model.LegacyTaskFailureContext;
import com.kholodilin.repogrowth.collection.model.OrphanLegacyRunRow;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Persistence port for collector snapshot headers, history mapping, and legacy run/job rows. */
public interface CollectorHistoryStore {
  void upsertSnapshotHeader(
      long repositoryId, String family, LocalDate businessDate, Instant observedAt);

  void insertHistoryMapping(long taskId, String jobType, long runId);

  String targetKeyForTask(long taskId);

  long ensureLegacyRun(long repositoryId, LocalDate businessDate);

  void upsertLegacyJob(
      long runId,
      long repositoryId,
      String jobType,
      LocalDate businessDate,
      String status,
      String errorCode,
      String errorMessage);

  void refreshLegacyRun(long runId);

  Optional<LegacyTaskFailureContext> legacyTaskContext(long taskId);

  List<OrphanLegacyRunRow> orphanRunningRuns(long minimumAgeMillis);

  void insertFailedLegacyJobIfAbsent(
      long runId,
      long repositoryId,
      String jobType,
      LocalDate businessDate,
      String errorCode,
      String errorMessage);
}

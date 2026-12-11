package com.kholodilin.repogrowth.stats.repository;

import com.kholodilin.repogrowth.stats.model.LanguageSnapshotState;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageBytes;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageSnapshot;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Persistence for repository language snapshots and collection state. */
public interface LanguageSnapshotRepository {

  Optional<Long> insertSnapshotIfAbsent(
      long repositoryId, String observationId, Instant observedAt, boolean empty);

  void insertItems(long snapshotId, List<RepositoryLanguageBytes> items);

  void recordSuccess(long repositoryId, long snapshotId, Instant observedAt);

  void recordFailure(long repositoryId, Instant attemptedAt, String errorCode, String errorMessage);

  Optional<LanguageSnapshotState> findState(long repositoryId);

  Map<Long, RepositoryLanguageSnapshot> findLatestSuccessByRepositoryIds(
      Collection<Long> repositoryIds);
}

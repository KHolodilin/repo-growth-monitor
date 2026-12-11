package com.kholodilin.repogrowth.stats.service;

import com.kholodilin.collector.contracts.CollectorProtocol.LanguageBytes;
import com.kholodilin.collector.contracts.CollectorProtocol.LanguageBytesObservation;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageBytes;
import com.kholodilin.repogrowth.stats.repository.LanguageSnapshotRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@RequiredArgsConstructor
@Service
public class LanguageSnapshotApplyService implements LanguageSnapshotApply {
  private final LanguageSnapshotRepository snapshots;
  private final Clock clock;

  @Override
  @Transactional
  public void applySuccess(
      long repositoryId,
      String observationId,
      Instant observedAt,
      LanguageBytesObservation languages) {
    Objects.requireNonNull(observationId, "observationId");
    Objects.requireNonNull(observedAt, "observedAt");
    LanguageBytesObservation observation = Objects.requireNonNull(languages, "languages");
    boolean empty = observation.isEmpty();
    var snapshotId =
        snapshots.insertSnapshotIfAbsent(repositoryId, observationId, observedAt, empty);
    if (snapshotId.isEmpty()) {
      return;
    }
    if (!empty) {
      snapshots.insertItems(snapshotId.get(), toItems(observation.entries()));
    }
    snapshots.recordSuccess(repositoryId, snapshotId.get(), observedAt);
  }

  @Override
  @Transactional
  public void applyFailure(
      long repositoryId, Instant attemptedAt, String errorCode, String errorMessage) {
    Instant attempt = attemptedAt == null ? clock.instant() : attemptedAt;
    snapshots.recordFailure(repositoryId, attempt, errorCode, errorMessage);
  }

  private static List<RepositoryLanguageBytes> toItems(List<LanguageBytes> entries) {
    return entries.stream()
        .map(row -> new RepositoryLanguageBytes(row.language(), row.bytes()))
        .toList();
  }
}

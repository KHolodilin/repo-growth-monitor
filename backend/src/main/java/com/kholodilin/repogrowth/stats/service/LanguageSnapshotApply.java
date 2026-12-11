package com.kholodilin.repogrowth.stats.service;

import com.kholodilin.collector.contracts.CollectorProtocol.LanguageBytesObservation;
import java.time.Instant;

/** Collection orchestration port for persisting language snapshot outcomes. */
public interface LanguageSnapshotApply {

  void applySuccess(
      long repositoryId,
      String observationId,
      Instant observedAt,
      LanguageBytesObservation languages);

  void applyFailure(long repositoryId, Instant attemptedAt, String errorCode, String errorMessage);
}

package com.kholodilin.repogrowth.administration.service;

import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import java.time.Instant;

/**
 * Administration-owned contract for refreshing publication metadata from a verified observation.
 * Collection consumes this port; {@link PublicationService} implements it.
 */
public interface RepositoryMetadataPublication {
  void metadata(long repositoryId, RepositoryObservation remote, Instant observedAt);
}

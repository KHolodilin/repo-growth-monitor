package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.repogrowth.administration.service.RepositoryMetadataPublication;
import com.kholodilin.repogrowth.catalog.service.DiscoveredRepositoryCatalog;
import com.kholodilin.repogrowth.credentials.service.DiscoveredRepositoryCredentials;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Applies DISCOVER_REPOSITORIES snapshots into catalog and credential bindings. */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class DiscoveryResultApplier {
  private final DiscoveredRepositoryCatalog catalog;
  private final RepositoryMetadataPublication publication;
  private final ObjectProvider<DiscoveredRepositoryCredentials> credentials;

  public void discover(JobRequest job, Snapshot snapshot) {
    for (RepositoryObservation remote : snapshot.discoveredRepositories()) {
      applyOne(job, snapshot, remote);
    }
  }

  private void applyOne(JobRequest job, Snapshot snapshot, RepositoryObservation remote) {
    if (job.repository() != null
        && (remote.owner() == null
            || !remote.owner().login().equalsIgnoreCase(job.repository().owner())))
      throw new IllegalArgumentException("Discovery owner identity mismatch");
    var discovered = catalog.upsertDiscovered(remote, snapshot.observedAt());
    publication.metadata(discovered.repositoryId(), discovered.remote(), snapshot.observedAt());
    attachCredential(job, discovered.repositoryId());
  }

  private void attachCredential(JobRequest job, long repositoryId) {
    if (job.authorization() == null) {
      return;
    }
    DiscoveredRepositoryCredentials binding = credentials.getIfAvailable();
    if (binding != null) {
      binding.attachDiscovered(repositoryId, job.authorization().credentialRef());
    }
  }
}

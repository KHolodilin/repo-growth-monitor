package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import com.kholodilin.repogrowth.credentials.service.UserMembershipService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Applies DISCOVER_REPOSITORIES snapshots into catalog and credential bindings. */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class DiscoveryResultApplier {
  private final CatalogSnapshotApply catalog;
  private final PublicationService publication;

  @Autowired(required = false)
  private CredentialVault credentialVault;

  @Autowired(required = false)
  private UserMembershipService memberships;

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
    bindCredential(job, discovered.repositoryId());
  }

  private void bindCredential(JobRequest job, long repositoryId) {
    if (credentialVault == null || job.authorization() == null) {
      return;
    }
    String ref = job.authorization().credentialRef();
    var userId = credentialVault.userIdForCredentialRef(ref);
    if (userId.isPresent()) {
      if (memberships != null) {
        memberships.upsertDiscovered(userId.get(), repositoryId, ref, true);
      }
      return;
    }
    credentialVault.bind(repositoryId, ref);
  }
}

package com.kholodilin.repogrowth.collection.util;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import com.kholodilin.repogrowth.credentials.service.UserMembershipService;

/** Applies DISCOVER_REPOSITORIES snapshots into catalog and credential bindings. */
public final class CollectorDiscoveryApplier {
  private CollectorDiscoveryApplier() {}

  public static void discover(
      CatalogSnapshotApply catalog,
      PublicationService publication,
      CredentialVault credentialVault,
      UserMembershipService memberships,
      JobRequest job,
      Snapshot snapshot) {
    for (RepositoryObservation remote : snapshot.discoveredRepositories()) {
      applyOne(catalog, publication, credentialVault, memberships, job, snapshot, remote);
    }
  }

  private static void applyOne(
      CatalogSnapshotApply catalog,
      PublicationService publication,
      CredentialVault credentialVault,
      UserMembershipService memberships,
      JobRequest job,
      Snapshot snapshot,
      RepositoryObservation remote) {
    if (job.repository() != null
        && (remote.owner() == null
            || !remote.owner().login().equalsIgnoreCase(job.repository().owner())))
      throw new IllegalArgumentException("Discovery owner identity mismatch");
    var discovered = catalog.upsertDiscovered(remote, snapshot.observedAt());
    publication.metadata(discovered.repositoryId(), discovered.remote(), snapshot.observedAt());
    bindCredential(credentialVault, memberships, job, discovered.repositoryId());
  }

  private static void bindCredential(
      CredentialVault credentialVault,
      UserMembershipService memberships,
      JobRequest job,
      long repositoryId) {
    if (credentialVault == null || job.authorization() == null) {
      return;
    }
    String ref = job.authorization().credentialRef();
    var userId = credentialVault.userIdForCredentialRef(ref);
    if (userId.isPresent()) {
      if (memberships != null) {
        memberships.upsertDiscovered(userId.get(), repositoryId, ref, true);
      }
      // User PATs must not overwrite the shared repository_credential binding.
      return;
    }
    credentialVault.bind(repositoryId, ref);
  }
}

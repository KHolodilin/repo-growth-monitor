package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.OwnerObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.administration.service.RepositoryMetadataPublication;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply.DiscoveredApplyResult;
import com.kholodilin.repogrowth.catalog.service.DiscoveredRepositoryCatalog;
import com.kholodilin.repogrowth.credentials.service.DiscoveredRepositoryCredentials;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class DiscoveryResultApplierTest {
  private static final Instant OBSERVED = Instant.parse("2026-12-03T12:00:00Z");

  DiscoveredRepositoryCatalog catalog;
  RepositoryMetadataPublication publication;
  DiscoveredRepositoryCredentials credentials;
  ObjectProvider<DiscoveredRepositoryCredentials> provider;
  DiscoveryResultApplier applier;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    catalog = mock(DiscoveredRepositoryCatalog.class);
    publication = mock(RepositoryMetadataPublication.class);
    credentials = mock(DiscoveredRepositoryCredentials.class);
    provider = mock(ObjectProvider.class);
    when(provider.getIfAvailable()).thenReturn(credentials);
    applier = new DiscoveryResultApplier(catalog, publication, provider);
  }

  @Test
  void upsertsPublishesAndAttachesCredentialInOrder() {
    RepositoryObservation remote = observation("Owner");
    when(catalog.upsertDiscovered(remote, OBSERVED))
        .thenReturn(new DiscoveredApplyResult(41L, remote));

    applier.discover(job("owner", scope("owner-7")), snapshot(remote));

    var order = inOrder(catalog, publication, credentials);
    order.verify(catalog).upsertDiscovered(remote, OBSERVED);
    order.verify(publication).metadata(41L, remote, OBSERVED);
    order.verify(credentials).attachDiscovered(41L, "owner-7");
  }

  @Test
  void skipsCredentialAttachmentWithoutAuthorizationOrPort() {
    RepositoryObservation remote = observation("owner");
    when(catalog.upsertDiscovered(remote, OBSERVED))
        .thenReturn(new DiscoveredApplyResult(41L, remote));

    applier.discover(job("owner", null), snapshot(remote));
    verifyNoInteractions(credentials);

    when(provider.getIfAvailable()).thenReturn(null);
    applier.discover(job("owner", scope("owner-7")), snapshot(remote));
    verify(publication, org.mockito.Mockito.times(2)).metadata(41L, remote, OBSERVED);
    verifyNoInteractions(credentials);
  }

  @Test
  void rejectsDiscoveryForAnotherOwnerBeforeTouchingCatalog() {
    RepositoryObservation remote = observation("someone-else");

    assertThatThrownBy(() -> applier.discover(job("owner", scope("owner-7")), snapshot(remote)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("owner identity mismatch");
    verify(catalog, never()).upsertDiscovered(any(), any());
    verifyNoInteractions(publication, credentials);
    assertThat(remote.owner().login()).isEqualTo("someone-else");
  }

  private static AuthorizationScope scope(String ref) {
    return new AuthorizationScope(UUID.randomUUID().toString(), ref);
  }

  private static JobRequest job(String owner, AuthorizationScope authorization) {
    return new JobRequest(
        CollectorProtocol.VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        authorization == null ? TaskType.STATS : TaskType.DISCOVER_REPOSITORIES,
        new RepositoryTarget("1", owner, "repo"),
        LocalDate.parse("2026-12-03"),
        1L,
        Parameters.repository(),
        "rgm-results",
        OBSERVED.plusSeconds(60),
        authorization);
  }

  private static Snapshot snapshot(RepositoryObservation remote) {
    Snapshot snapshot = mock(Snapshot.class);
    when(snapshot.observedAt()).thenReturn(OBSERVED);
    when(snapshot.discoveredRepositories()).thenReturn(List.of(remote));
    return snapshot;
  }

  private static RepositoryObservation observation(String ownerLogin) {
    RepositoryObservation remote = mock(RepositoryObservation.class);
    OwnerObservation owner = mock(OwnerObservation.class);
    when(owner.login()).thenReturn(ownerLogin);
    when(remote.owner()).thenReturn(owner);
    return remote;
  }
}

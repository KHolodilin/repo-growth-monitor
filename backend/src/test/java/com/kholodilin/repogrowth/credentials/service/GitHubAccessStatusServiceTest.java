package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.collection.configuration.OrchestrationProperties;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.service.CollectionRequestService;
import com.kholodilin.repogrowth.collection.service.CollectorNodeMonitor;
import com.kholodilin.repogrowth.credentials.repository.CredentialJdbcRepository;
import com.kholodilin.repogrowth.credentials.service.GitHubAccessStatusService.TokenState;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class GitHubAccessStatusServiceTest {

  private CredentialJdbcRepository credentials;
  private ObjectProvider<CollectionRequestService> orchestration;
  private ObjectProvider<OrchestrationSettings> orchestrationProperties;
  private ObjectProvider<CollectorNodeMonitor> nodeMonitor;
  private GitHubAccessStatusService service;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    credentials = mock(CredentialJdbcRepository.class);
    orchestration = mock(ObjectProvider.class);
    orchestrationProperties = mock(ObjectProvider.class);
    nodeMonitor = mock(ObjectProvider.class);
    service =
        new GitHubAccessStatusService(
            credentials, orchestration, orchestrationProperties, nodeMonitor);
  }

  @Test
  void reportsMissingWhenNoVaultCredentialExists() {
    when(credentials.hasActiveCredential()).thenReturn(false);

    assertThat(service.status())
        .isEqualTo(new GitHubAccessStatusService.Status(false, TokenState.MISSING));
    verify(orchestration, never()).getIfAvailable();
  }

  @Test
  void reportsMissingWhenTheCredentialTableCannotBeRead() {
    when(credentials.hasActiveCredential()).thenReturn(false);

    assertThat(service.status())
        .isEqualTo(new GitHubAccessStatusService.Status(false, TokenState.MISSING));
    verify(orchestration, never()).getIfAvailable();
  }

  @Test
  void reportsOrchestrationDisabledWhenCollectionCommandsAreNotWired() {
    when(credentials.hasActiveCredential()).thenReturn(true);
    when(orchestration.getIfAvailable()).thenReturn(null);

    assertThat(service.status())
        .isEqualTo(new GitHubAccessStatusService.Status(true, TokenState.ORCHESTRATION_DISABLED));
  }

  @Test
  void reportsCollectorUnavailableWhenNoEnabledNodesAreConfigured() {
    when(credentials.hasActiveCredential()).thenReturn(true);
    when(orchestration.getIfAvailable()).thenReturn(mock(CollectionRequestService.class));
    when(orchestrationProperties.getIfAvailable())
        .thenReturn(
            new OrchestrationProperties(
                    true, null, null, null, null, null, null, null, true, List.of(), List.of())
                .toSettings());

    assertThat(service.status())
        .isEqualTo(new GitHubAccessStatusService.Status(true, TokenState.COLLECTOR_UNAVAILABLE));
  }

  @Test
  void reportsCollectorUnavailableWhenMonitorSaysNoNodeIsEligible() {
    when(credentials.hasActiveCredential()).thenReturn(true);
    when(orchestration.getIfAvailable()).thenReturn(mock(CollectionRequestService.class));
    var node =
        new OrchestrationProperties.Node(
            "node-a", "default", URI.create("http://collector.example"), true, "token");
    when(orchestrationProperties.getIfAvailable())
        .thenReturn(
            new OrchestrationProperties(
                    true, null, null, null, null, null, null, null, true, List.of(node), List.of())
                .toSettings());
    CollectorNodeMonitor monitor = mock(CollectorNodeMonitor.class);
    when(nodeMonitor.getIfAvailable()).thenReturn(monitor);
    when(monitor.eligible("node-a")).thenReturn(false);

    assertThat(service.status())
        .isEqualTo(new GitHubAccessStatusService.Status(true, TokenState.COLLECTOR_UNAVAILABLE));
  }

  @Test
  void aStoredCredentialWithAReachableCollectorIsUnverifiedNotOk() {
    when(credentials.hasActiveCredential()).thenReturn(true);
    when(orchestration.getIfAvailable()).thenReturn(mock(CollectionRequestService.class));
    var node =
        new OrchestrationProperties.Node(
            "node-a", "default", URI.create("http://collector.example"), true, "token");
    when(orchestrationProperties.getIfAvailable())
        .thenReturn(
            new OrchestrationProperties(
                    true, null, null, null, null, null, null, null, true, List.of(node), List.of())
                .toSettings());
    when(nodeMonitor.getIfAvailable()).thenReturn(null);

    assertThat(service.status())
        .isEqualTo(new GitHubAccessStatusService.Status(true, TokenState.UNVERIFIED));
  }
}

package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.repository.CollectionRequestJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.credentials.model.AccessCheckSchedulingUnavailable;
import com.kholodilin.repogrowth.credentials.service.AccessCheckJobScheduler.ScheduledJob;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import tools.jackson.databind.json.JsonMapper;

class AccessCheckJobSchedulerImplTest {

  Clock clock = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC);
  CollectionRequestJdbcRepository requests = mock(CollectionRequestJdbcRepository.class);
  JsonMapper json = JsonMapper.builder().build();

  @SuppressWarnings("unchecked")
  ObjectProvider<CollectorNodeEligibility> nodeEligibility = mock(ObjectProvider.class);

  private AccessCheckJobSchedulerImpl scheduler(OrchestrationSettings settings) {
    when(nodeEligibility.getIfAvailable()).thenReturn(null);
    return new AccessCheckJobSchedulerImpl(requests, settings, json, clock, nodeEligibility);
  }

  @Test
  void lockDelegatesToAdvisoryLock() {
    AccessCheckJobSchedulerImpl scheduler = scheduler(enabledSettings(List.of()));
    scheduler.lockOwnerAccessCheck(42L, 7L);
    verify(requests).advisoryLock(java.util.Objects.hash("access-check", 42L, 7L));
  }

  @Test
  void lockUserDelegatesToAdvisoryLock() {
    AccessCheckJobSchedulerImpl scheduler = scheduler(enabledSettings(List.of()));
    scheduler.lockUserAccessCheck(9L, 3L);
    verify(requests).advisoryLock(java.util.Objects.hash("user-access-check", 9L, 3L));
  }

  @Test
  void disabledSettingsThrowSchedulingUnavailable() {
    OrchestrationSettings disabled =
        new OrchestrationSettings(
            false,
            "default",
            "rgm-results",
            Duration.ofHours(1),
            Duration.ofSeconds(30),
            Duration.ofSeconds(5),
            Duration.ofSeconds(2),
            Duration.ofSeconds(5),
            true,
            List.of(),
            List.of());
    AccessCheckJobSchedulerImpl scheduler = scheduler(disabled);

    assertThatThrownBy(() ->
            scheduler.scheduleOwnerAccessCheck(
                1L,
                "orbit",
                "owner-1",
                1L,
                new AuthorizationScope(UUID.randomUUID().toString(), "owner-1")))
        .isInstanceOf(AccessCheckSchedulingUnavailable.class)
        .hasMessageContaining("Collector is not available");
  }

  @Test
  void nullSettingsThrowSchedulingUnavailable() {
    AccessCheckJobSchedulerImpl scheduler = scheduler(null);
    assertThatThrownBy(() ->
            scheduler.scheduleOwnerAccessCheck(
                1L,
                "orbit",
                "owner-1",
                1L,
                new AuthorizationScope(UUID.randomUUID().toString(), "owner-1")))
        .isInstanceOf(AccessCheckSchedulingUnavailable.class);
  }

  @Test
  void emptyPoolThrowsServiceUnavailable() {
    AccessCheckJobSchedulerImpl scheduler = scheduler(enabledSettings(List.of()));
    assertThatThrownBy(() ->
            scheduler.scheduleOwnerAccessCheck(
                1L,
                "orbit",
                "owner-1",
                1L,
                new AuthorizationScope(UUID.randomUUID().toString(), "owner-1")))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("No collector is configured");
  }

  @Test
  void schedulesAccessCheckJobAgainstEligibleNode() {
    OrchestrationSettings.Node node =
        new OrchestrationSettings.Node(
            "node-a",
            "default",
            URI.create("https://node-a.example"),
            true,
            "service-token-01234567890123456789");
    AccessCheckJobSchedulerImpl scheduler = scheduler(enabledSettings(List.of(node)));

    when(requests.upsertCollectorNode(eq("node-a"), eq("default"), anyString())).thenReturn(9L);
    when(requests.insertCredentialRequest(any(), any(), eq("owner-1"))).thenReturn(11L);
    when(requests.insertAccessCheckTask(
            any(),
            eq(11L),
            anyString(),
            anyString(),
            anyString(),
            anyLong(),
            any(),
            any(),
            eq("owner-1")))
        .thenReturn(22L);

    AuthorizationScope authority =
        new AuthorizationScope("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", "owner-1");
    ScheduledJob scheduled =
        scheduler.scheduleOwnerAccessCheck(10L, "orbit", "owner-1", 3L, authority);

    assertThat(scheduled.requestId()).isNotNull();
    assertThat(scheduled.taskId()).isNotNull();
    assertThat(scheduled.attemptId()).isNotNull();
    verify(requests).insertAttempt(eq(scheduled.attemptId()), eq(22L), eq(9L));
    verify(requests)
        .insertDispatch(
            eq(scheduled.attemptId()), eq("https://node-a.example"), anyString(), any());
  }

  private static OrchestrationSettings enabledSettings(List<OrchestrationSettings.Node> nodes) {
    return new OrchestrationSettings(
        true,
        "default",
        "rgm-results",
        Duration.ofHours(1),
        Duration.ofSeconds(30),
        Duration.ofSeconds(5),
        Duration.ofSeconds(2),
        Duration.ofSeconds(5),
        true,
        nodes,
        List.of());
  }
}

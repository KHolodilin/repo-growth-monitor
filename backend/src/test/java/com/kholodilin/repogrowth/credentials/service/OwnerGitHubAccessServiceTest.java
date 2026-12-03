package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.AccessCheckObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.ErrorCode;
import com.kholodilin.collector.contracts.CollectorProtocol.Failure;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.credentials.model.OwnerCredentialMetadata;
import com.kholodilin.repogrowth.credentials.repository.OwnerGitHubAccessJdbcRepository;
import com.kholodilin.repogrowth.credentials.repository.OwnerGitHubAccessJdbcRepository.AccessCheckRow;
import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.OwnerAdminAssignment;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

@ExtendWith(MockitoExtension.class)
class OwnerGitHubAccessServiceTest {

  @Mock CredentialVault vault;
  @Mock OwnerGitHubAccessJdbcRepository checks;
  @Mock OwnerAdminService ownerAdmins;
  @Mock AccessCheckJobScheduler accessCheckJobs;
  @Mock PlatformTransactionManager tm;
  Clock clock = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC);
  OwnerGitHubAccessService service;

  AppUser user =
      new AppUser(
          5L,
          "mock",
          "admin2",
          "Admin2",
          true,
          Instant.now(),
          Instant.now(),
          Instant.now(),
          List.of(AppRole.USER));
  OwnerAdminAssignment owner = new OwnerAdminAssignment(10L, 90050L, "orbit", "USER", true);

  @BeforeEach
  void setUp() {
    lenient().when(tm.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    service =
        new OwnerGitHubAccessService(vault, checks, ownerAdmins, accessCheckJobs, tm, clock);
    lenient().when(ownerAdmins.findOwnerByLogin("orbit")).thenReturn(Optional.of(owner));
    lenient().when(ownerAdmins.isAdmin(5L, 10L)).thenReturn(true);
  }

  @Test
  void getConnectionReturnsEmptyWhenNoToken() {
    when(vault.findActiveOwnerCredential(10L)).thenReturn(Optional.empty());
    var response = service.getConnection("orbit", user);
    assertThat(response.configured()).isFalse();
    assertThat(response.credential()).isNull();
    assertThat(response.owner().login()).isEqualTo("orbit");
  }

  @Test
  void applyCheckResultIgnoresStaleVersionAndMapsObservation() {
    UUID taskId = UUID.randomUUID();
    AccessCheckRow row =
        new AccessCheckRow(
            UUID.randomUUID(),
            10L,
            "owner-10",
            1L,
            "PENDING",
            null,
            null,
            taskId,
            null,
            clock.instant(),
            clock.instant());
    when(checks.findByCollectionTaskId(taskId)).thenReturn(Optional.of(row));
    when(vault.findActiveOwnerCredential(10L))
        .thenReturn(
            Optional.of(
                new OwnerCredentialMetadata(
                    "owner-10", 10L, "t", null, 2L, false, null, 5L)));

    service.applyCheckResult(
        taskId,
        new ResultDelivery(
            CollectorProtocol.VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            taskId,
            UUID.randomUUID(),
            TaskType.CHECK_GITHUB_ACCESS,
            null,
            JobState.SUCCEEDED,
            snapshot("SUCCESS", "ok"),
            null));
    verify(checks, never()).updateResult(any(), any(), any(), any(), any());

    when(vault.findActiveOwnerCredential(10L))
        .thenReturn(
            Optional.of(
                new OwnerCredentialMetadata(
                    "owner-10", 10L, "t", null, 1L, false, null, 5L)));
    service.applyCheckResult(
        taskId,
        new ResultDelivery(
            CollectorProtocol.VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            taskId,
            UUID.randomUUID(),
            TaskType.CHECK_GITHUB_ACCESS,
            null,
            JobState.SUCCEEDED,
            snapshot("NO_REPOS", "Token accepted. Traffic access has not been checked yet."),
            null));
    verify(checks)
        .updateResult(
            eq(row.id()),
            eq("NO_REPOS"),
            eq("NO_REPOS"),
            eq("Token accepted. Traffic access has not been checked yet."),
            any());
  }

  @Test
  void applyCheckResultMapsFailureStates() {
    UUID taskId = UUID.randomUUID();
    AccessCheckRow row =
        new AccessCheckRow(
            UUID.randomUUID(),
            10L,
            "owner-10",
            1L,
            "PENDING",
            null,
            null,
            taskId,
            null,
            clock.instant(),
            clock.instant());
    when(checks.findByCollectionTaskId(taskId)).thenReturn(Optional.of(row));
    when(vault.findActiveOwnerCredential(10L))
        .thenReturn(
            Optional.of(
                new OwnerCredentialMetadata(
                    "owner-10", 10L, "t", null, 1L, false, null, 5L)));

    service.applyCheckResult(
        taskId,
        new ResultDelivery(
            CollectorProtocol.VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            taskId,
            UUID.randomUUID(),
            TaskType.CHECK_GITHUB_ACCESS,
            null,
            JobState.FAILED,
            null,
            new Failure(ErrorCode.RATE_LIMITED, true, "rate", null)));
    verify(checks).updateResult(eq(row.id()), eq("RATE_LIMITED"), eq("RATE_LIMITED"), any(), any());
  }

  private static Snapshot snapshot(String outcome, String summary) {
    return new Snapshot(
        Instant.parse("2026-12-03T12:00:00Z"),
        true,
        Map.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        null,
        null,
        null,
        List.of(),
        null,
        null,
        null,
        null,
        false,
        false,
        false,
        null,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        null,
        null,
        0,
        List.of(),
        new AccessCheckObservation(outcome, summary, 0, 0, true));
  }
}

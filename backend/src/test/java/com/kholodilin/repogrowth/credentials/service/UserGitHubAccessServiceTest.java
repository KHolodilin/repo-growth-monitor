package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.AccessCheckObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.credentials.model.UserCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.UserGitHubAccessModels.ConnectionResponse;
import com.kholodilin.repogrowth.credentials.repository.UserGitHubAccessJdbcRepository;
import com.kholodilin.repogrowth.credentials.repository.UserGitHubAccessJdbcRepository.AccessCheckRow;
import com.kholodilin.repogrowth.credentials.service.AccessCheckJobScheduler.ScheduledJob;
import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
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
class UserGitHubAccessServiceTest {

  @Mock CredentialVault vault;
  @Mock UserGitHubAccessJdbcRepository checks;
  @Mock UserAccountService users;
  @Mock AccessCheckJobScheduler accessCheckJobs;
  @Mock PlatformTransactionManager tm;
  Clock clock = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC);
  UserGitHubAccessService service;

  AppUser user =
      new AppUser(
          42L,
          "github-mock",
          "10042",
          "Newcomer",
          true,
          Instant.now(),
          Instant.now(),
          Instant.now(),
          List.of(AppRole.USER));

  UserCredentialMetadata credential =
      new UserCredentialMetadata(
          "user-42",
          42L,
          "Newcomer · personal",
          null,
          1L,
          false,
          Instant.parse("2027-01-01T00:00:00Z"),
          42L);

  @BeforeEach
  void setUp() {
    lenient().when(tm.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    service = new UserGitHubAccessService(vault, checks, users, accessCheckJobs, tm, clock);
  }

  @Test
  void getConnectionEmptyWhenNoToken() {
    when(vault.findActiveUserCredential(42L)).thenReturn(Optional.empty());
    ConnectionResponse response = service.getConnection(user);
    assertThat(response.configured()).isFalse();
    assertThat(response.credential()).isNull();
  }

  @Test
  void addTokenStoresPersonalCredential() {
    when(vault.findActiveUserCredential(42L)).thenReturn(Optional.of(credential));
    when(checks.findLatestForUserAndVersion(42L, 1L)).thenReturn(Optional.empty());
    ConnectionResponse response =
        service.addToken(user, null, null, "ghp_secret_token_value", null);
    verify(vault)
        .putUserToken(eq(42L), eq("Newcomer · personal"), eq(null), eq("ghp_secret_token_value"), eq(null), eq(42L));
    assertThat(response.configured()).isTrue();
  }

  @Test
  void startCheckSchedulesUserJob() {
    UUID taskId = UUID.randomUUID();
    AuthorizationScope scope = new AuthorizationScope(UUID.randomUUID().toString(), "user-42");
    when(vault.findActiveUserCredential(42L)).thenReturn(Optional.of(credential));
    when(checks.findInFlightForUserAndVersion(42L, 1L)).thenReturn(Optional.empty());
    when(vault.discoveryScope("user-42")).thenReturn(scope);
    when(users.findGithubLogin(42L)).thenReturn(Optional.of("newcomer"));
    when(accessCheckJobs.scheduleUserAccessCheck(42L, "newcomer", "user-42", 1L, scope))
        .thenReturn(new ScheduledJob(UUID.randomUUID(), taskId, UUID.randomUUID()));
    when(checks.findById(any()))
        .thenAnswer(
            invocation ->
                Optional.of(
                    new AccessCheckRow(
                        invocation.getArgument(0),
                        42L,
                        "user-42",
                        1L,
                        "PENDING",
                        null,
                        null,
                        taskId,
                        null,
                        clock.instant(),
                        clock.instant())));

    var response = service.startCheck(user);
    assertThat(response.state()).isEqualTo("PENDING");
    verify(accessCheckJobs).lockUserAccessCheck(42L, 1L);
  }

  @Test
  void startCheckRequiresToken() {
    when(vault.findActiveUserCredential(42L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.startCheck(user)).isInstanceOf(ApiException.class);
  }

  @Test
  void applyCheckResultMapsSuccess() {
    UUID taskId = UUID.randomUUID();
    UUID checkId = UUID.randomUUID();
    when(checks.findByCollectionTaskId(taskId))
        .thenReturn(
            Optional.of(
                new AccessCheckRow(
                    checkId,
                    42L,
                    "user-42",
                    1L,
                    "PENDING",
                    null,
                    null,
                    taskId,
                    null,
                    clock.instant(),
                    clock.instant())));
    when(vault.findActiveUserCredential(42L)).thenReturn(Optional.of(credential));
    service.applyCheckResult(taskId, succeeded(taskId, snapshot("SUCCESS", "ok")));
    verify(checks).updateResult(eq(checkId), eq("SUCCESS"), eq("SUCCESS"), eq("ok"), any());
  }

  @Test
  void applyCheckResultIgnoresStaleVersion() {
    UUID taskId = UUID.randomUUID();
    when(checks.findByCollectionTaskId(taskId))
        .thenReturn(
            Optional.of(
                new AccessCheckRow(
                    UUID.randomUUID(),
                    42L,
                    "user-42",
                    1L,
                    "PENDING",
                    null,
                    null,
                    taskId,
                    null,
                    clock.instant(),
                    clock.instant())));
    when(vault.findActiveUserCredential(42L))
        .thenReturn(
            Optional.of(
                new UserCredentialMetadata("user-42", 42L, "n", null, 2L, false, null, 42L)));
    service.applyCheckResult(taskId, succeeded(taskId, snapshot("SUCCESS", "ok")));
    verify(checks, never()).updateResult(any(), anyString(), anyString(), anyString(), any());
  }

  private static ResultDelivery succeeded(UUID taskId, Snapshot snapshot) {
    return new ResultDelivery(
        CollectorProtocol.VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        taskId,
        UUID.randomUUID(),
        TaskType.CHECK_GITHUB_ACCESS,
        null,
        JobState.SUCCEEDED,
        snapshot,
        null);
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

  @Test
  void deleteTokenRevokes() {
    service.deleteToken(user);
    verify(vault).revokeUserToken(42L);
  }
}

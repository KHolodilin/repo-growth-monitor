package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.AccessCheckObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.ErrorCode;
import com.kholodilin.collector.contracts.CollectorProtocol.Failure;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.credentials.model.AccessCheckSchedulingUnavailable;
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
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class UserGitHubAccessServiceTest {

  @Mock CredentialVault vault;
  @Mock UserGitHubAccessJdbcRepository checks;
  @Mock UserAccountService users;
  @Mock AccessCheckJobScheduler accessCheckJobs;
  ObjectProvider<AccessCheckJobScheduler> accessCheckJobsProvider;
  @Mock TransactionTemplate tx;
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
    lenient()
        .when(tx.execute(any()))
        .thenAnswer(inv ->
            inv.getArgument(0, org.springframework.transaction.support.TransactionCallback.class)
                .doInTransaction(new SimpleTransactionStatus()));
    lenient()
        .doAnswer(inv -> {
          inv.getArgument(0, java.util.function.Consumer.class)
              .accept(new SimpleTransactionStatus());
          return null;
        })
        .when(tx)
        .executeWithoutResult(any());
    accessCheckJobsProvider = mock(ObjectProvider.class);
    lenient().when(accessCheckJobsProvider.getIfAvailable()).thenReturn(accessCheckJobs);
    service = new UserGitHubAccessService(vault, checks, users, accessCheckJobsProvider, tx, clock);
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
        .putUserToken(
            eq(42L),
            eq("Newcomer · personal"),
            eq(null),
            eq("ghp_secret_token_value"),
            eq(null),
            eq(42L));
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
        .thenAnswer(invocation ->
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
        null,
        new AccessCheckObservation(outcome, summary, 0, 0, true));
  }

  @Test
  void deleteTokenRevokes() {
    service.deleteToken(user);
    verify(vault).revokeUserToken(42L);
  }

  @Test
  void requireUserRejectsNullAndDisabled() {
    assertThatThrownBy(() -> service.getConnection(null)).isInstanceOf(ApiException.class);
    AppUser disabled =
        new AppUser(
            42L,
            "github-mock",
            "10042",
            "Blocked",
            false,
            null,
            Instant.now(),
            Instant.now(),
            List.of(AppRole.USER));
    assertThatThrownBy(() -> service.getConnection(disabled)).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.addToken(disabled, "n", "d", "ghp_x", null))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.replaceToken(disabled, "ghp_x", null, 1L))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.deleteToken(disabled)).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.startCheck(disabled)).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.getCheck(disabled, UUID.randomUUID()))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void getConnectionIncludesLastCheckAndHelpers() {
    UUID checkId = UUID.randomUUID();
    when(vault.findActiveUserCredential(42L)).thenReturn(Optional.of(credential));
    when(checks.findLatestForUserAndVersion(42L, 1L))
        .thenReturn(
            Optional.of(
                new AccessCheckRow(
                    checkId,
                    42L,
                    "user-42",
                    1L,
                    "SUCCESS",
                    "SUCCESS",
                    "ok",
                    null,
                    clock.instant(),
                    clock.instant(),
                    clock.instant())));
    ConnectionResponse response = service.getConnection(user);
    assertThat(response.configured()).isTrue();
    assertThat(response.credential().lastCheck().id()).isEqualTo(checkId);
    assertThat(service.isConfigured(42L)).isTrue();
    when(vault.findActiveUserCredential(42L)).thenReturn(Optional.empty());
    assertThat(service.isConfigured(42L)).isFalse();
  }

  @Test
  void addAndReplaceUseExplicitNameAndBlankDescription() {
    when(vault.findActiveUserCredential(42L)).thenReturn(Optional.of(credential));
    when(checks.findLatestForUserAndVersion(42L, 1L)).thenReturn(Optional.empty());
    service.addToken(user, "  Custom  ", "  ", "ghp_secret_token_value", null);
    verify(vault)
        .putUserToken(
            eq(42L), eq("Custom"), eq(null), eq("ghp_secret_token_value"), eq(null), eq(42L));

    service.replaceToken(user, "ghp_replacement_token", null, 1L);
    verify(vault).replaceUserToken(42L, "ghp_replacement_token", null, 1L);
  }

  @Test
  void startCheckCoalescesInFlightAndHandlesUnavailableScheduler() {
    UUID checkId = UUID.randomUUID();
    AccessCheckRow inflight =
        new AccessCheckRow(
            checkId,
            42L,
            "user-42",
            1L,
            "PENDING",
            null,
            null,
            UUID.randomUUID(),
            null,
            clock.instant(),
            clock.instant());
    when(vault.findActiveUserCredential(42L)).thenReturn(Optional.of(credential));
    when(checks.findInFlightForUserAndVersion(42L, 1L)).thenReturn(Optional.of(inflight));
    assertThat(service.startCheck(user).coalesced()).isTrue();

    when(checks.findInFlightForUserAndVersion(42L, 1L)).thenReturn(Optional.empty());
    when(checks.findById(any()))
        .thenAnswer(invocation ->
            Optional.of(
                new AccessCheckRow(
                    invocation.getArgument(0),
                    42L,
                    "user-42",
                    1L,
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    "Collector is not available to check GitHub access.",
                    null,
                    clock.instant(),
                    clock.instant(),
                    clock.instant())));
    UserGitHubAccessService withoutScheduler =
        new UserGitHubAccessService(vault, checks, users, emptyScheduler(), tx, clock);
    assertThat(withoutScheduler.startCheck(user).state()).isEqualTo("UNAVAILABLE");

    when(vault.discoveryScope("user-42"))
        .thenReturn(new AuthorizationScope(UUID.randomUUID().toString(), "user-42"));
    when(users.findGithubLogin(42L)).thenReturn(Optional.empty());
    doThrow(new AccessCheckSchedulingUnavailable("down"))
        .when(accessCheckJobs)
        .scheduleUserAccessCheck(anyLong(), anyString(), anyString(), anyLong(), any());
    assertThat(service.startCheck(user).state()).isEqualTo("UNAVAILABLE");
  }

  @Test
  void getCheckReturnsRowOrNotFound() {
    UUID checkId = UUID.randomUUID();
    AccessCheckRow row =
        new AccessCheckRow(
            checkId,
            42L,
            "user-42",
            1L,
            "SUCCESS",
            "SUCCESS",
            "ok",
            null,
            clock.instant(),
            clock.instant(),
            clock.instant());
    when(checks.findByIdForUser(checkId, 42L)).thenReturn(Optional.of(row));
    assertThat(service.getCheck(user, checkId).state()).isEqualTo("SUCCESS");
    when(checks.findByIdForUser(checkId, 42L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.getCheck(user, checkId)).isInstanceOf(ApiException.class);
  }

  @Test
  void applyCheckResultIgnoresMissingRows() {
    UUID taskId = UUID.randomUUID();
    when(checks.findByCollectionTaskId(taskId)).thenReturn(Optional.empty());
    service.applyCheckResult(taskId, succeeded(taskId, snapshot("SUCCESS", "ok")));
    verify(checks, never()).updateResult(any(), anyString(), anyString(), anyString(), any());
  }

  @ParameterizedTest
  @MethodSource("observationOutcomes")
  void applyCheckResultMapsObservations(String outcome, String expectedState, String expectedCode) {
    UUID taskId = UUID.randomUUID();
    AccessCheckRow row = pendingRow(taskId);
    when(checks.findByCollectionTaskId(taskId)).thenReturn(Optional.of(row));
    when(vault.findActiveUserCredential(42L)).thenReturn(Optional.of(credential));
    service.applyCheckResult(taskId, succeeded(taskId, snapshot(outcome, "summary")));
    verify(checks)
        .updateResult(eq(row.id()), eq(expectedState), eq(expectedCode), eq("summary"), any());
  }

  static Stream<Arguments> observationOutcomes() {
    return Stream.of(
        Arguments.of("SUCCESS", "SUCCESS", "SUCCESS"),
        Arguments.of("NO_REPOS", "NO_REPOS", "NO_REPOS"),
        Arguments.of("TOKEN_REJECTED", "TOKEN_REJECTED", "TOKEN_REJECTED"),
        Arguments.of("PARTIAL", "PARTIAL", "PARTIAL"),
        Arguments.of("RATE_LIMITED", "RATE_LIMITED", "RATE_LIMITED"),
        Arguments.of("UNAVAILABLE", "UNAVAILABLE", "UNAVAILABLE"),
        Arguments.of("WEIRD", "UNAVAILABLE", "WEIRD"));
  }

  @ParameterizedTest
  @MethodSource("failureCodes")
  void applyCheckResultMapsFailures(ErrorCode code, String expectedState, String expectedResult) {
    UUID taskId = UUID.randomUUID();
    AccessCheckRow row = pendingRow(taskId);
    when(checks.findByCollectionTaskId(taskId)).thenReturn(Optional.of(row));
    when(vault.findActiveUserCredential(42L)).thenReturn(Optional.of(credential));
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
            new Failure(code, true, "detail", null)));
    verify(checks).updateResult(eq(row.id()), eq(expectedState), eq(expectedResult), any(), any());
  }

  static Stream<Arguments> failureCodes() {
    return Stream.of(
        Arguments.of(ErrorCode.RATE_LIMITED, "RATE_LIMITED", "RATE_LIMITED"),
        Arguments.of(ErrorCode.AUTHENTICATION_FAILED, "TOKEN_REJECTED", "TOKEN_REJECTED"),
        Arguments.of(ErrorCode.PERMISSION_DENIED, "TOKEN_REJECTED", "TOKEN_REJECTED"),
        Arguments.of(ErrorCode.SOURCE_UNAVAILABLE, "UNAVAILABLE", "SOURCE_UNAVAILABLE"),
        Arguments.of(ErrorCode.DEADLINE_EXCEEDED, "UNAVAILABLE", "DEADLINE_EXCEEDED"),
        Arguments.of(ErrorCode.INTERNAL_ERROR, "UNAVAILABLE", "INTERNAL_ERROR"),
        Arguments.of(ErrorCode.INVALID_REQUEST, "UNAVAILABLE", "INVALID_REQUEST"));
  }

  @Test
  void applyCheckResultHandlesIncompleteSuccessPayload() {
    UUID taskId = UUID.randomUUID();
    AccessCheckRow row = pendingRow(taskId);
    when(checks.findByCollectionTaskId(taskId)).thenReturn(Optional.of(row));
    when(vault.findActiveUserCredential(42L)).thenReturn(Optional.of(credential));
    Snapshot emptyAccess =
        new Snapshot(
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
            null,
            null);
    service.applyCheckResult(taskId, succeeded(taskId, emptyAccess));
    verify(checks)
        .updateResult(
            eq(row.id()),
            eq("UNAVAILABLE"),
            eq("UNAVAILABLE"),
            eq("Collector did not return an access check observation."),
            any());

    ResultDelivery incomplete = mock(ResultDelivery.class);
    when(incomplete.status()).thenReturn(JobState.SUCCEEDED);
    when(incomplete.snapshot()).thenReturn(null);
    service.applyCheckResult(taskId, incomplete);
    verify(checks)
        .updateResult(
            eq(row.id()),
            eq("UNAVAILABLE"),
            eq("UNAVAILABLE"),
            eq("Check result was incomplete."),
            any());

    ResultDelivery failedWithoutFailure = mock(ResultDelivery.class);
    when(failedWithoutFailure.status()).thenReturn(JobState.FAILED);
    when(failedWithoutFailure.failure()).thenReturn(null);
    service.applyCheckResult(taskId, failedWithoutFailure);
    verify(checks)
        .updateResult(
            eq(row.id()),
            eq("UNAVAILABLE"),
            eq("UNAVAILABLE"),
            eq("Collector failed while checking GitHub access."),
            any());

    Failure blankMessage = mock(Failure.class);
    when(blankMessage.code()).thenReturn(ErrorCode.SOURCE_NOT_FOUND);
    when(blankMessage.message()).thenReturn("  ");
    ResultDelivery blankFailureDelivery = mock(ResultDelivery.class);
    when(blankFailureDelivery.status()).thenReturn(JobState.FAILED);
    when(blankFailureDelivery.failure()).thenReturn(blankMessage);
    service.applyCheckResult(taskId, blankFailureDelivery);
    verify(checks)
        .updateResult(
            eq(row.id()),
            eq("UNAVAILABLE"),
            eq("SOURCE_NOT_FOUND"),
            eq("Check temporarily unavailable. Try again later."),
            any());
  }

  private AccessCheckRow pendingRow(UUID taskId) {
    return new AccessCheckRow(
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
        clock.instant());
  }

  @SuppressWarnings("unchecked")
  private static ObjectProvider<AccessCheckJobScheduler> emptyScheduler() {
    ObjectProvider<AccessCheckJobScheduler> provider = mock(ObjectProvider.class);
    lenient().when(provider.getIfAvailable()).thenReturn(null);
    return provider;
  }
}

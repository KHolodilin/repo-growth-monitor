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
import com.kholodilin.repogrowth.credentials.model.OwnerCredentialMetadata;
import com.kholodilin.repogrowth.credentials.repository.OwnerGitHubAccessJdbcRepository;
import com.kholodilin.repogrowth.credentials.repository.OwnerGitHubAccessJdbcRepository.AccessCheckRow;
import com.kholodilin.repogrowth.credentials.service.AccessCheckJobScheduler.ScheduledJob;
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
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class OwnerGitHubAccessServiceTest {

  @Mock CredentialVault vault;
  @Mock OwnerGitHubAccessJdbcRepository checks;
  @Mock OwnerAdminService ownerAdmins;
  @Mock AccessCheckJobScheduler accessCheckJobs;
  ObjectProvider<AccessCheckJobScheduler> accessCheckJobsProvider;
  @Mock TransactionTemplate tx;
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
  AppUser disabled =
      new AppUser(
          6L,
          "mock",
          "blocked",
          "Blocked",
          false,
          Instant.now(),
          Instant.now(),
          Instant.now(),
          List.of(AppRole.USER));
  OwnerAdminAssignment owner = new OwnerAdminAssignment(10L, 90050L, "orbit", "USER", true);
  OwnerCredentialMetadata credential =
      new OwnerCredentialMetadata(
          "owner-10",
          10L,
          "orbit · primary",
          "desc",
          1L,
          false,
          Instant.parse("2027-01-01T00:00:00Z"),
          5L);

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
    service =
        new OwnerGitHubAccessService(
            vault, checks, ownerAdmins, accessCheckJobsProvider, tx, clock);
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
  void getConnectionIncludesLastCheck() {
    AccessCheckRow last =
        new AccessCheckRow(
            UUID.randomUUID(),
            10L,
            "owner-10",
            1L,
            "SUCCESS",
            "SUCCESS",
            "ok",
            UUID.randomUUID(),
            clock.instant(),
            clock.instant(),
            clock.instant());
    when(vault.findActiveOwnerCredential(10L)).thenReturn(Optional.of(credential));
    when(checks.findLatestForOwnerAndVersion(10L, 1L)).thenReturn(Optional.of(last));
    var response = service.getConnection("orbit", user);
    assertThat(response.configured()).isTrue();
    assertThat(response.credential().name()).isEqualTo("orbit · primary");
    assertThat(response.credential().lastCheck().state()).isEqualTo("SUCCESS");
  }

  @Test
  void addReplaceDeleteTokenRoundTripThroughVault() {
    when(vault.findActiveOwnerCredential(10L)).thenReturn(Optional.of(credential));
    when(checks.findLatestForOwnerAndVersion(10L, 1L)).thenReturn(Optional.empty());
    service.addToken("orbit", user, null, null, "ghp_secret", null);
    verify(vault).putOwnerToken(10L, "orbit · primary", null, "ghp_secret", null, 5L);
    service.replaceToken("orbit", user, "ghp_new", null, 1L);
    verify(vault).replaceOwnerToken(10L, "ghp_new", null, 1L);
    service.deleteToken("orbit", user);
    verify(vault).revokeOwnerToken(10L);
  }

  @Test
  void requireOwnerAdminDeniesDisabledOrForeignUsers() {
    assertThatThrownBy(() -> service.getConnection("orbit", null)).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.getConnection("orbit", disabled))
        .isInstanceOf(ApiException.class);
    when(ownerAdmins.isAdmin(5L, 10L)).thenReturn(false);
    assertThatThrownBy(() -> service.getConnection("orbit", user)).isInstanceOf(ApiException.class);
    when(ownerAdmins.findOwnerByLogin("missing")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.getConnection("missing", user))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void startCheckCoalescesInFlightCheck() {
    AccessCheckRow inFlight =
        new AccessCheckRow(
            UUID.randomUUID(),
            10L,
            "owner-10",
            1L,
            "PENDING",
            null,
            null,
            UUID.randomUUID(),
            null,
            clock.instant(),
            clock.instant());
    when(vault.findActiveOwnerCredential(10L)).thenReturn(Optional.of(credential));
    when(checks.findInFlightForOwnerAndVersion(10L, 1L)).thenReturn(Optional.of(inFlight));
    var response = service.startCheck("orbit", user);
    assertThat(response.coalesced()).isTrue();
    assertThat(response.checkId()).isEqualTo(inFlight.id());
    verify(accessCheckJobs).lockOwnerAccessCheck(10L, 1L);
    verify(accessCheckJobs, never())
        .scheduleOwnerAccessCheck(anyLong(), anyString(), anyString(), anyLong(), any());
  }

  @Test
  void startCheckSchedulesCollectorJob() {
    UUID taskId = UUID.randomUUID();
    UUID checkId = UUID.randomUUID();
    AuthorizationScope scope = new AuthorizationScope(UUID.randomUUID().toString(), "owner-10");
    when(vault.findActiveOwnerCredential(10L)).thenReturn(Optional.of(credential));
    when(checks.findInFlightForOwnerAndVersion(10L, 1L)).thenReturn(Optional.empty());
    when(vault.discoveryScope("owner-10")).thenReturn(scope);
    when(accessCheckJobs.scheduleOwnerAccessCheck(10L, "orbit", "owner-10", 1L, scope))
        .thenReturn(new ScheduledJob(UUID.randomUUID(), taskId, UUID.randomUUID()));
    when(checks.findById(any()))
        .thenAnswer(invocation -> {
          UUID id = invocation.getArgument(0);
          return Optional.of(
              new AccessCheckRow(
                  id,
                  10L,
                  "owner-10",
                  1L,
                  "PENDING",
                  null,
                  null,
                  taskId,
                  null,
                  clock.instant(),
                  clock.instant()));
        });
    var response = service.startCheck("orbit", user);
    assertThat(response.coalesced()).isFalse();
    assertThat(response.state()).isEqualTo("PENDING");
    ArgumentCaptor<AccessCheckRow> inserted = ArgumentCaptor.forClass(AccessCheckRow.class);
    verify(checks).insert(inserted.capture());
    assertThat(inserted.getValue().collectionTaskId()).isEqualTo(taskId);
  }

  @Test
  void startCheckRecordsUnavailableWhenSchedulerMissingOrThrows() {
    when(vault.findActiveOwnerCredential(10L)).thenReturn(Optional.of(credential));
    when(checks.findInFlightForOwnerAndVersion(10L, 1L)).thenReturn(Optional.empty());
    when(checks.findById(any()))
        .thenAnswer(invocation ->
            Optional.of(
                new AccessCheckRow(
                    invocation.getArgument(0),
                    10L,
                    "owner-10",
                    1L,
                    "UNAVAILABLE",
                    "UNAVAILABLE",
                    "Collector is not available to check GitHub access.",
                    null,
                    clock.instant(),
                    clock.instant(),
                    clock.instant())));

    OwnerGitHubAccessService withoutScheduler =
        new OwnerGitHubAccessService(vault, checks, ownerAdmins, emptyScheduler(), tx, clock);
    assertThat(withoutScheduler.startCheck("orbit", user).state()).isEqualTo("UNAVAILABLE");

    when(vault.discoveryScope("owner-10"))
        .thenReturn(new AuthorizationScope(UUID.randomUUID().toString(), "owner-10"));
    doThrow(new AccessCheckSchedulingUnavailable("down"))
        .when(accessCheckJobs)
        .scheduleOwnerAccessCheck(anyLong(), anyString(), anyString(), anyLong(), any());
    assertThat(service.startCheck("orbit", user).state()).isEqualTo("UNAVAILABLE");
  }

  @Test
  void startCheckRequiresConfiguredToken() {
    when(vault.findActiveOwnerCredential(10L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.startCheck("orbit", user)).isInstanceOf(ApiException.class);
  }

  @Test
  void getCheckReturnsRowOrNotFound() {
    UUID checkId = UUID.randomUUID();
    AccessCheckRow row =
        new AccessCheckRow(
            checkId,
            10L,
            "owner-10",
            1L,
            "SUCCESS",
            "SUCCESS",
            "ok",
            null,
            clock.instant(),
            clock.instant(),
            clock.instant());
    when(checks.findByIdForOwner(checkId, 10L)).thenReturn(Optional.of(row));
    assertThat(service.getCheck("orbit", checkId, user).state()).isEqualTo("SUCCESS");
    when(checks.findByIdForOwner(checkId, 10L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.getCheck("orbit", checkId, user))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void applyCheckResultIgnoresMissingOrStaleRows() {
    UUID taskId = UUID.randomUUID();
    when(checks.findByCollectionTaskId(taskId)).thenReturn(Optional.empty());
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

    AccessCheckRow row = pendingRow(taskId);
    when(checks.findByCollectionTaskId(taskId)).thenReturn(Optional.of(row));
    when(vault.findActiveOwnerCredential(10L))
        .thenReturn(
            Optional.of(
                new OwnerCredentialMetadata("owner-10", 10L, "t", null, 2L, false, null, 5L)));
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
  }

  @ParameterizedTest
  @MethodSource("observationOutcomes")
  void applyCheckResultMapsObservations(String outcome, String expectedState, String expectedCode) {
    UUID taskId = UUID.randomUUID();
    AccessCheckRow row = pendingRow(taskId);
    when(checks.findByCollectionTaskId(taskId)).thenReturn(Optional.of(row));
    when(vault.findActiveOwnerCredential(10L)).thenReturn(Optional.of(credential));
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
            snapshot(outcome, "summary"),
            null));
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
    when(vault.findActiveOwnerCredential(10L)).thenReturn(Optional.of(credential));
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
    when(vault.findActiveOwnerCredential(10L)).thenReturn(Optional.of(credential));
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
            emptyAccess,
            null));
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

  @SuppressWarnings("unchecked")
  private static ObjectProvider<AccessCheckJobScheduler> emptyScheduler() {
    ObjectProvider<AccessCheckJobScheduler> provider = mock(ObjectProvider.class);
    lenient().when(provider.getIfAvailable()).thenReturn(null);
    return provider;
  }
}

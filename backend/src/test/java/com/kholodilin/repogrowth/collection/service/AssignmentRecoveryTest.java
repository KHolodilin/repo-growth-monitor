package com.kholodilin.repogrowth.collection.service;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.model.RecoveryActiveTaskRow;
import com.kholodilin.repogrowth.collection.model.RecoveryAttemptDispatchRow;
import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.collection.repository.AssignmentRecoveryJdbcRepository;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class AssignmentRecoveryTest {

  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
  private static final UUID JOB = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
  private static final UUID ATTEMPT = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");

  private AssignmentRecoveryJdbcRepository recoveryRepo;
  private TransactionTemplate tx;
  private AssignmentRecovery recovery;
  private JsonMapper json;

  @BeforeEach
  void setUp() {
    recoveryRepo = mock(AssignmentRecoveryJdbcRepository.class);
    tx = mock(TransactionTemplate.class);
    when(tx.execute(any()))
        .thenAnswer(inv ->
            inv.getArgument(0, org.springframework.transaction.support.TransactionCallback.class)
                .doInTransaction(new SimpleTransactionStatus()));
    doAnswer(
            inv -> {
              inv.getArgument(0, java.util.function.Consumer.class)
                  .accept(new SimpleTransactionStatus());
              return null;
            })
        .when(tx)
        .executeWithoutResult(any());
    json = JsonMapper.builder().build();
    OrchestrationSettings settings =
        new OrchestrationSettings(
            true,
            "default",
            "rgm-results",
            Duration.ofHours(1),
            Duration.ofSeconds(30),
            Duration.ofSeconds(5),
            Duration.ofSeconds(2),
            Duration.ofSeconds(5),
            true,
            List.of(
                new OrchestrationSettings.Node(
                    "node-a",
                    "default",
                    URI.create("http://collector-a"),
                    true,
                    "service-token-01234567890123456789"),
                new OrchestrationSettings.Node(
                    "node-b",
                    "default",
                    URI.create("http://collector-b"),
                    true,
                    "service-token-01234567890123456789")),
            List.of());
    RecoverySettings policy =
        new RecoverySettings(
            true, Duration.ofMinutes(1), Duration.ofSeconds(30), Duration.ofMinutes(2), 3, 10, 3);
    CollectionCredentialGate gate = mock(CollectionCredentialGate.class);
    when(gate.vaultAvailable()).thenReturn(false);
    recovery =
        new AssignmentRecovery(
            recoveryRepo,
            tx,
            settings,
            policy,
            json,
            mock(LegacyCollectionRunFinalizer.class),
            gate);
    when(recoveryRepo.clockTimestamp()).thenReturn(NOW);
  }

  @Test
  void reassignReturnsNotActiveWhenNoOpenTaskExists() {
    when(recoveryRepo.lockActiveTask(JOB)).thenReturn(List.of());

    var result = recovery.reassign(JOB, ATTEMPT, "node-b");

    assertThat(result.changed()).isFalse();
    assertThat(result.reason()).isEqualTo(OrchestrationStates.REASON_NOT_ACTIVE);
  }

  @Test
  void reassignRefusesStaleAttemptIds() {
    UUID current = UUID.randomUUID();
    when(recoveryRepo.lockActiveTask(JOB)).thenReturn(List.of(activeTask(current)));

    var result = recovery.reassign(JOB, ATTEMPT, "node-b");

    assertThat(result.changed()).isFalse();
    assertThat(result.reason()).isEqualTo(OrchestrationStates.REASON_NOT_CURRENT);
    assertThat(result.attemptId()).isEqualTo(current);
  }

  @Test
  void reassignCreatesReplacementAttemptOnAnotherNode() {
    when(recoveryRepo.lockActiveTask(JOB)).thenReturn(List.of(activeTask(ATTEMPT)));
    when(recoveryRepo.lockAttemptDispatch(ATTEMPT)).thenReturn(dispatchAttempt("node-a", 1));
    when(recoveryRepo.upsertCollectorNode(eq("node-b"), eq("default"), anyString())).thenReturn(9L);

    var result = recovery.reassign(JOB, ATTEMPT, "node-b");

    assertThat(result.changed()).isTrue();
    assertThat(result.reason()).isEqualTo(OrchestrationStates.REASON_REASSIGNED);
    assertThat(result.attemptId()).isNotEqualTo(ATTEMPT);
    verify(recoveryRepo).supersedeAttempt(eq(ATTEMPT), eq(NOW));
    verify(recoveryRepo).insertAttempt(any(), eq(55L), eq(2), eq(9L));
    verify(recoveryRepo).insertDispatch(any(), eq("http://collector-b"), anyString(), any());
  }

  @Test
  void attemptLimitFailsTaskWithoutReassignment() {
    LegacyCollectionRunFinalizer legacyRuns = mock(LegacyCollectionRunFinalizer.class);
    recovery =
        new AssignmentRecovery(
            recoveryRepo,
            tx,
            new OrchestrationSettings(
                true,
                "default",
                "rgm-results",
                Duration.ofHours(1),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5),
                Duration.ofSeconds(2),
                Duration.ofSeconds(5),
                true,
                List.of(
                    new OrchestrationSettings.Node(
                        "node-b",
                        "default",
                        URI.create("http://collector-b"),
                        true,
                        "service-token-01234567890123456789")),
                List.of()),
            new RecoverySettings(
                true,
                Duration.ofMinutes(1),
                Duration.ofSeconds(30),
                Duration.ofMinutes(2),
                3,
                10,
                3),
            json,
            legacyRuns,
            mock(CollectionCredentialGate.class));
    when(recoveryRepo.clockTimestamp()).thenReturn(NOW);
    when(recoveryRepo.lockActiveTask(JOB)).thenReturn(List.of(activeTask(ATTEMPT)));
    when(recoveryRepo.lockAttemptDispatch(ATTEMPT)).thenReturn(dispatchAttempt("node-a", 3));

    var result = recovery.reassign(JOB, ATTEMPT, "node-b");

    assertThat(result.changed()).isFalse();
    assertThat(result.reason()).isEqualTo(OrchestrationStates.REASON_ATTEMPT_LIMIT);
    verify(recoveryRepo).failAttempt(ATTEMPT);
    verify(recoveryRepo).failTask(55L);
    verify(legacyRuns).recordTaskFailure(eq(55L), anyString(), anyString());
    verify(recoveryRepo).failRequestIfIdle(88L);
    verify(recoveryRepo, never()).insertAttempt(any(), anyLong(), anyInt(), anyLong());
  }

  @Test
  void reassignFailsWhenTheCurrentBindingIsMissing() {
    CollectionCredentialGate gate = mock(CollectionCredentialGate.class);
    when(gate.vaultAvailable()).thenReturn(true);
    when(gate.scope(42L)).thenReturn(null);
    recovery =
        new AssignmentRecovery(
            recoveryRepo,
            tx,
            new OrchestrationSettings(
                true,
                "default",
                "rgm-results",
                Duration.ofHours(1),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5),
                Duration.ofSeconds(2),
                Duration.ofSeconds(5),
                true,
                List.of(
                    new OrchestrationSettings.Node(
                        "node-b",
                        "default",
                        URI.create("http://collector-b"),
                        true,
                        "service-token-01234567890123456789")),
                List.of()),
            new RecoverySettings(
                true,
                Duration.ofMinutes(1),
                Duration.ofSeconds(30),
                Duration.ofMinutes(2),
                3,
                10,
                3),
            json,
            mock(LegacyCollectionRunFinalizer.class),
            gate);
    when(recoveryRepo.clockTimestamp()).thenReturn(NOW);
    when(recoveryRepo.lockActiveTask(JOB)).thenReturn(List.of(activeTask(ATTEMPT)));
    when(recoveryRepo.lockAttemptDispatch(ATTEMPT)).thenReturn(dispatchAttempt("node-a", 1));

    var result = recovery.reassign(JOB, ATTEMPT, "node-b");

    assertThat(result.changed()).isFalse();
    assertThat(result.reason()).isEqualTo("STALE_BINDING");
    verify(recoveryRepo).failAttempt(ATTEMPT);
    verify(recoveryRepo).failTask(55L);
    verify(recoveryRepo).blockDispatch(ATTEMPT, "STALE_BINDING");
    verify(recoveryRepo).failRequestIfIdle(88L);
    verify(recoveryRepo, never()).insertAttempt(any(), anyLong(), anyInt(), anyLong());
  }

  @Test
  void reassignFailsWhenCredentialLookupThrows() {
    CollectionCredentialGate gate = mock(CollectionCredentialGate.class);
    when(gate.vaultAvailable()).thenReturn(true);
    when(gate.scope(42L)).thenThrow(new IllegalStateException("vault down"));
    recovery =
        new AssignmentRecovery(
            recoveryRepo,
            tx,
            new OrchestrationSettings(
                true,
                "default",
                "rgm-results",
                Duration.ofHours(1),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5),
                Duration.ofSeconds(2),
                Duration.ofSeconds(5),
                true,
                List.of(
                    new OrchestrationSettings.Node(
                        "node-b",
                        "default",
                        URI.create("http://collector-b"),
                        true,
                        "service-token-01234567890123456789")),
                List.of()),
            new RecoverySettings(
                true,
                Duration.ofMinutes(1),
                Duration.ofSeconds(30),
                Duration.ofMinutes(2),
                3,
                10,
                3),
            json,
            mock(LegacyCollectionRunFinalizer.class),
            gate);
    when(recoveryRepo.clockTimestamp()).thenReturn(NOW);
    when(recoveryRepo.lockActiveTask(JOB)).thenReturn(List.of(activeTask(ATTEMPT)));
    when(recoveryRepo.lockAttemptDispatch(ATTEMPT)).thenReturn(dispatchAttempt("node-a", 1));

    var result = recovery.reassign(JOB, ATTEMPT, "node-b");

    assertThat(result.reason()).isEqualTo("STALE_BINDING");
    verify(recoveryRepo).failRequestIfIdle(88L);
  }

  @Test
  void reassignWritesAuthorizationWhenTheOriginalEnvelopeHadNone() {
    CollectionCredentialGate gate = mock(CollectionCredentialGate.class);
    when(gate.vaultAvailable()).thenReturn(true);
    AuthorizationScope current =
        new AuthorizationScope(UUID.randomUUID().toString(), "github-main");
    when(gate.scope(42L)).thenReturn(current);
    recovery =
        new AssignmentRecovery(
            recoveryRepo,
            tx,
            new OrchestrationSettings(
                true,
                "default",
                "rgm-results",
                Duration.ofHours(1),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5),
                Duration.ofSeconds(2),
                Duration.ofSeconds(5),
                true,
                List.of(
                    new OrchestrationSettings.Node(
                        "node-b",
                        "default",
                        URI.create("http://collector-b"),
                        true,
                        "service-token-01234567890123456789")),
                List.of()),
            new RecoverySettings(
                true,
                Duration.ofMinutes(1),
                Duration.ofSeconds(30),
                Duration.ofMinutes(2),
                3,
                10,
                3),
            json,
            mock(LegacyCollectionRunFinalizer.class),
            gate);
    when(recoveryRepo.clockTimestamp()).thenReturn(NOW);
    when(recoveryRepo.lockActiveTask(JOB)).thenReturn(List.of(activeTask(ATTEMPT)));
    when(recoveryRepo.lockAttemptDispatch(ATTEMPT))
        .thenReturn(dispatchAttemptWithoutAuthorization("node-a", 1));
    when(recoveryRepo.upsertCollectorNode(eq("node-b"), eq("default"), anyString())).thenReturn(9L);

    var result = recovery.reassign(JOB, ATTEMPT, "node-b");

    assertThat(result.changed()).isTrue();
    verify(recoveryRepo)
        .setTaskAuthorization(UUID.fromString(current.context()), "github-main", 55L);
  }

  @Test
  void reassignWritesTheCurrentAuthorizationWhenTheBindingChanged() {
    CollectionCredentialGate gate = mock(CollectionCredentialGate.class);
    when(gate.vaultAvailable()).thenReturn(true);
    AuthorizationScope current =
        new AuthorizationScope(UUID.randomUUID().toString(), "github-main");
    when(gate.scope(42L)).thenReturn(current);
    recovery =
        new AssignmentRecovery(
            recoveryRepo,
            tx,
            new OrchestrationSettings(
                true,
                "default",
                "rgm-results",
                Duration.ofHours(1),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5),
                Duration.ofSeconds(2),
                Duration.ofSeconds(5),
                true,
                List.of(
                    new OrchestrationSettings.Node(
                        "node-b",
                        "default",
                        URI.create("http://collector-b"),
                        true,
                        "service-token-01234567890123456789")),
                List.of()),
            new RecoverySettings(
                true,
                Duration.ofMinutes(1),
                Duration.ofSeconds(30),
                Duration.ofMinutes(2),
                3,
                10,
                3),
            json,
            mock(LegacyCollectionRunFinalizer.class),
            gate);
    when(recoveryRepo.clockTimestamp()).thenReturn(NOW);
    when(recoveryRepo.lockActiveTask(JOB)).thenReturn(List.of(activeTask(ATTEMPT)));
    when(recoveryRepo.lockAttemptDispatch(ATTEMPT)).thenReturn(dispatchAttempt("node-a", 1));
    when(recoveryRepo.upsertCollectorNode(eq("node-b"), eq("default"), anyString())).thenReturn(9L);

    var result = recovery.reassign(JOB, ATTEMPT, "node-b");

    assertThat(result.changed()).isTrue();
    verify(recoveryRepo)
        .setTaskAuthorization(UUID.fromString(current.context()), "github-main", 55L);
  }

  @Test
  void reassignKeepsAuthorizationWhenTheBindingIsUnchanged() {
    CollectionCredentialGate gate = mock(CollectionCredentialGate.class);
    when(gate.vaultAvailable()).thenReturn(true);
    AuthorizationScope current =
        new AuthorizationScope("cccccccc-cccc-cccc-cccc-cccccccccccc", "github-main");
    when(gate.scope(42L)).thenReturn(current);
    recovery =
        new AssignmentRecovery(
            recoveryRepo,
            tx,
            new OrchestrationSettings(
                true,
                "default",
                "rgm-results",
                Duration.ofHours(1),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5),
                Duration.ofSeconds(2),
                Duration.ofSeconds(5),
                true,
                List.of(
                    new OrchestrationSettings.Node(
                        "node-b",
                        "default",
                        URI.create("http://collector-b"),
                        true,
                        "service-token-01234567890123456789")),
                List.of()),
            new RecoverySettings(
                true,
                Duration.ofMinutes(1),
                Duration.ofSeconds(30),
                Duration.ofMinutes(2),
                3,
                10,
                3),
            json,
            mock(LegacyCollectionRunFinalizer.class),
            gate);
    when(recoveryRepo.clockTimestamp()).thenReturn(NOW);
    when(recoveryRepo.lockActiveTask(JOB)).thenReturn(List.of(activeTask(ATTEMPT)));
    when(recoveryRepo.lockAttemptDispatch(ATTEMPT))
        .thenReturn(dispatchAttemptWithAuthorization("node-a", 1, current));
    when(recoveryRepo.upsertCollectorNode(eq("node-b"), eq("default"), anyString())).thenReturn(9L);

    var result = recovery.reassign(JOB, ATTEMPT, "node-b");

    assertThat(result.changed()).isTrue();
    verify(recoveryRepo, never()).setTaskAuthorization(any(), anyString(), anyLong());
  }

  @Test
  void reassignUsesTheOriginalEnvelopeWhenTheRepositoryIsUnbound() {
    when(recoveryRepo.lockActiveTask(JOB))
        .thenReturn(List.of(new RecoveryActiveTaskRow(55L, 88L, ATTEMPT, "RUNNING", null, null)));
    when(recoveryRepo.lockAttemptDispatch(ATTEMPT)).thenReturn(dispatchAttempt("node-a", 1));
    when(recoveryRepo.upsertCollectorNode(eq("node-b"), eq("default"), anyString())).thenReturn(9L);

    var result = recovery.reassign(JOB, ATTEMPT, "node-b");

    assertThat(result.changed()).isTrue();
    verify(recoveryRepo, never()).setTaskAuthorization(any(), anyString(), anyLong());
  }

  @Test
  void reassignRejectsTerminalAndTooRecentAttempts() {
    when(recoveryRepo.lockActiveTask(JOB))
        .thenReturn(List.of(new RecoveryActiveTaskRow(55L, 88L, ATTEMPT, "FAILED", 42L, null)));
    assertThat(recovery.reassign(JOB, ATTEMPT, "node-b").reason())
        .isEqualTo(OrchestrationStates.REASON_TERMINAL);

    when(recoveryRepo.lockActiveTask(JOB)).thenReturn(List.of(activeTask(ATTEMPT)));
    when(recoveryRepo.lockAttemptDispatch(ATTEMPT))
        .thenReturn(
            new RecoveryAttemptDispatchRow(
                "SUCCEEDED",
                NOW.minus(Duration.ofMinutes(5)),
                1,
                "default",
                "node-a",
                json.writeValueAsString(jobEnvelope())));
    assertThat(recovery.reassign(JOB, ATTEMPT, "node-b").reason())
        .isEqualTo(OrchestrationStates.REASON_NOT_ACTIVE);

    when(recoveryRepo.lockAttemptDispatch(ATTEMPT))
        .thenReturn(
            new RecoveryAttemptDispatchRow(
                "RUNNING",
                NOW.minus(Duration.ofSeconds(5)),
                1,
                "default",
                "node-a",
                json.writeValueAsString(jobEnvelope())));
    assertThat(recovery.reassign(JOB, ATTEMPT, "node-b").reason())
        .isEqualTo(OrchestrationStates.REASON_TOO_RECENT);
  }

  @Test
  void reassignmentRequiresEnabledTargetInTheSamePool() {
    when(recoveryRepo.lockActiveTask(JOB)).thenReturn(List.of(activeTask(ATTEMPT)));
    when(recoveryRepo.lockAttemptDispatch(ATTEMPT)).thenReturn(dispatchAttempt("node-a", 1));

    assertThatThrownBy(() -> recovery.reassign(JOB, ATTEMPT, "missing-node"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("enabled configured node");

    recovery =
        new AssignmentRecovery(
            recoveryRepo,
            tx,
            new OrchestrationSettings(
                true,
                "default",
                "rgm-results",
                Duration.ofHours(1),
                Duration.ofSeconds(30),
                Duration.ofSeconds(5),
                Duration.ofSeconds(2),
                Duration.ofSeconds(5),
                true,
                List.of(
                    new OrchestrationSettings.Node(
                        "node-b",
                        "default",
                        URI.create("http://collector-b"),
                        false,
                        "service-token-01234567890123456789"),
                    new OrchestrationSettings.Node(
                        "node-c",
                        "other",
                        URI.create("http://collector-c"),
                        true,
                        "service-token-01234567890123456789")),
                List.of()),
            new RecoverySettings(
                true,
                Duration.ofMinutes(1),
                Duration.ofSeconds(30),
                Duration.ofMinutes(2),
                3,
                10,
                3),
            json,
            mock(LegacyCollectionRunFinalizer.class),
            mock(CollectionCredentialGate.class));
    assertThatThrownBy(() -> recovery.reassign(JOB, ATTEMPT, "node-b"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("enabled configured node");
    assertThatThrownBy(() -> recovery.reassign(JOB, ATTEMPT, "node-c"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("enabled configured node");
  }

  private RecoveryActiveTaskRow activeTask(UUID currentAttempt) {
    return new RecoveryActiveTaskRow(55L, 88L, currentAttempt, "RUNNING", 42L, UUID.randomUUID());
  }

  private RecoveryAttemptDispatchRow dispatchAttempt(String nodeKey, int attemptNo) {
    return new RecoveryAttemptDispatchRow(
        "RUNNING",
        NOW.minus(Duration.ofMinutes(5)),
        attemptNo,
        "default",
        nodeKey,
        json.writeValueAsString(jobEnvelope()));
  }

  private RecoveryAttemptDispatchRow dispatchAttemptWithAuthorization(
      String nodeKey, int attemptNo, AuthorizationScope authorization) {
    return new RecoveryAttemptDispatchRow(
        "RUNNING",
        NOW.minus(Duration.ofMinutes(5)),
        attemptNo,
        "default",
        nodeKey,
        json.writeValueAsString(jobEnvelope(authorization)));
  }

  private RecoveryAttemptDispatchRow dispatchAttemptWithoutAuthorization(
      String nodeKey, int attemptNo) {
    return new RecoveryAttemptDispatchRow(
        "RUNNING",
        NOW.minus(Duration.ofMinutes(5)),
        attemptNo,
        "default",
        nodeKey,
        json.writeValueAsString(jobEnvelopeWithoutAuthorization()));
  }

  private JobRequest jobEnvelope() {
    return jobEnvelope(new AuthorizationScope(UUID.randomUUID().toString(), "github-main"));
  }

  private JobRequest jobEnvelope(AuthorizationScope authorization) {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        JOB,
        ATTEMPT,
        TaskType.STATS,
        new RepositoryTarget("202", "owner", "repo"),
        LocalDate.parse("2026-06-01"),
        1,
        Parameters.repository(),
        "rgm-results",
        NOW.plusSeconds(3600),
        authorization);
  }

  private JobRequest jobEnvelopeWithoutAuthorization() {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        JOB,
        ATTEMPT,
        TaskType.STATS,
        new RepositoryTarget("202", "owner", "repo"),
        LocalDate.parse("2026-06-01"),
        1,
        Parameters.repository(),
        "rgm-results",
        NOW.plusSeconds(3600),
        null);
  }
}

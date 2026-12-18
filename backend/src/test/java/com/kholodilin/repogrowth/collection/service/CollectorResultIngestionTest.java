package com.kholodilin.repogrowth.collection.service;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.idempotency.ExecutionResult;
import com.kholodilin.idempotency.IdempotencyCall;
import com.kholodilin.idempotency.IdempotencyService;
import com.kholodilin.repogrowth.collection.model.IngestionCollectionTaskRow;
import com.kholodilin.repogrowth.collection.model.LockedAttemptDispatch;
import com.kholodilin.repogrowth.collection.repository.CollectorResultIngestionJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class CollectorResultIngestionTest {
  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
  private static final UUID JOB = UUID.randomUUID();
  private static final UUID ATTEMPT = UUID.randomUUID();
  private static final UUID COLLECTOR = UUID.randomUUID();
  CollectorResultIngestionJdbcRepository ingestion;
  CollectorResultIngestion service;
  JsonMapper json = JsonMapper.builder().build();

  @BeforeEach
  void setUp() {
    ingestion = mock(CollectorResultIngestionJdbcRepository.class);
    IdempotencyService idem = mock(IdempotencyService.class);
    IdempotencyCall call = mock(IdempotencyCall.class);
    when(idem.operation("APPLY_COLLECTOR_RESULT")).thenReturn(call);
    when(call.key(anyString())).thenReturn(call);
    when(call.request(any())).thenReturn(call);
    doAnswer(inv ->
            ((Supplier<ExecutionResult<CollectorResultIngestion.Applied>>) inv.getArgument(1))
                .get())
        .when(call)
        .execute(eq(CollectorResultIngestion.Applied.class), any());
    TransactionTemplate tx = mock(TransactionTemplate.class);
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
    service =
        new CollectorResultIngestion(
            ingestion, tx, idem, mock(CollectorHistoryApplier.class), json, Clock.systemUTC());
  }

  @Test
  void applyPaths() {
    var delivery = delivery();
    when(ingestion.lockRequestByJob(JOB)).thenReturn(List.of());
    assertThatThrownBy(() -> service.apply("node", delivery)).isInstanceOf(ApiException.class);

    when(ingestion.lockRequestByJob(JOB)).thenReturn(List.of(1L));
    when(ingestion.lockTask(JOB))
        .thenReturn(
            List.of(
                new IngestionCollectionTaskRow(9L, 1L, JOB, null, ATTEMPT, "RUNNING", null, null)));
    when(ingestion.lockAttempt(eq(ATTEMPT), eq(9L))).thenReturn(List.of(attempt("other")));
    assertThatThrownBy(() -> service.apply("node", delivery)).isInstanceOf(ApiException.class);
  }

  private ResultDelivery delivery() {
    return new ResultDelivery(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        COLLECTOR,
        JOB,
        ATTEMPT,
        TaskType.STATS,
        "42",
        JobState.SUCCEEDED,
        Snapshot.of(NOW, true, Map.of(), null, List.of(), List.of(), List.of(), null, null),
        null);
  }

  private LockedAttemptDispatch attempt(String node) {
    JobRequest job =
        new JobRequest(
            VERSION,
            UUID.randomUUID(),
            JOB,
            ATTEMPT,
            TaskType.STATS,
            new RepositoryTarget("42", "a", "r"),
            LocalDate.parse("2026-06-01"),
            1,
            Parameters.repository(),
            "d",
            NOW.plusSeconds(30));
    return new LockedAttemptDispatch(ATTEMPT, 3L, node, COLLECTOR, json.writeValueAsString(job));
  }
}

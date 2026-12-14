package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.collection.model.LegacyTaskFailureContext;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.model.OrphanLegacyRunRow;
import com.kholodilin.repogrowth.collection.repository.CollectorHistoryStore;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class LegacyCollectionRunFinalizerTest {
  private CollectorHistoryStore history;
  private LegacyCollectionRunFinalizer finalizer;

  @BeforeEach
  void setUp() {
    history = mock(CollectorHistoryStore.class);
    TransactionTemplate tx = mock(TransactionTemplate.class);
    when(tx.execute(any()))
        .thenAnswer(inv ->
            inv.getArgument(0, org.springframework.transaction.support.TransactionCallback.class)
                .doInTransaction(new SimpleTransactionStatus()));
    org.mockito.Mockito.doAnswer(
            inv -> {
              inv.getArgument(0, java.util.function.Consumer.class)
                  .accept(new SimpleTransactionStatus());
              return null;
            })
        .when(tx)
        .executeWithoutResult(any());
    finalizer = new LegacyCollectionRunFinalizer(history, tx);
  }

  @Test
  void mapsLegacyCollectTaskTypesOnly() {
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("STATS")).isEqualTo("REPOSITORY_STATS");
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("TRAFFIC")).isEqualTo("TRAFFIC");
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("REFERRERS")).isEqualTo("REFERRERS");
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("POPULAR_PATHS"))
        .isEqualTo("POPULAR_PATHS");
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("GROWTH_EVENTS"))
        .isEqualTo("GROWTH_EVENTS");
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("LANGUAGES")).isEqualTo("LANGUAGES");
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("DISCOVER_REPOSITORIES")).isNull();
    assertThat(LegacyCollectionRunFinalizer.legacyJobType("SEARCH_QUERY")).isNull();
    assertThat(LegacyCollectionRunFinalizer.legacyJobType(null)).isNull();
  }

  @Test
  void recordTaskFailureWritesMappedLegacyJobAndSkipsIncompleteRows() {
    finalizer.recordTaskFailure("not-a-number", "X", "msg");
    verify(history, never()).legacyTaskContext(anyLong());

    when(history.legacyTaskContext(1L)).thenReturn(Optional.empty());
    finalizer.recordTaskFailure(1L, "X", "msg");

    when(history.legacyTaskContext(2L))
        .thenReturn(
            Optional.of(
                new LegacyTaskFailureContext(null, "STATS", LocalDate.parse("2026-06-01"))));
    finalizer.recordTaskFailure(2, "X", "msg");

    when(history.legacyTaskContext(3L))
        .thenReturn(Optional.of(new LegacyTaskFailureContext(7L, "STATS", null)));
    finalizer.recordTaskFailure(3L, "X", "msg");

    when(history.legacyTaskContext(4L))
        .thenReturn(
            Optional.of(
                new LegacyTaskFailureContext(
                    7L, "DISCOVER_REPOSITORIES", LocalDate.parse("2026-06-01"))));
    finalizer.recordTaskFailure(4L, "X", "msg");
    verify(history, never()).ensureLegacyRun(anyLong(), any());

    when(history.legacyTaskContext(5L))
        .thenReturn(
            Optional.of(new LegacyTaskFailureContext(7L, "STATS", LocalDate.parse("2026-06-01"))));
    when(history.ensureLegacyRun(7L, LocalDate.parse("2026-06-01"))).thenReturn(11L);
    finalizer.recordTaskFailure(5L, "SOURCE_UNAVAILABLE", null);
    verify(history)
        .upsertLegacyJob(
            11L,
            7L,
            "REPOSITORY_STATS",
            LocalDate.parse("2026-06-01"),
            "FAILED",
            "SOURCE_UNAVAILABLE",
            "SOURCE_UNAVAILABLE");
    verify(history).refreshLegacyRun(11L);

    finalizer.recordTaskFailure(5L, "SOURCE_UNAVAILABLE", "boom");
    verify(history)
        .upsertLegacyJob(
            11L,
            7L,
            "REPOSITORY_STATS",
            LocalDate.parse("2026-06-01"),
            "FAILED",
            "SOURCE_UNAVAILABLE",
            "boom");
  }

  @Test
  void finalizeOrphanRunsClosesEachRunningRowAndTickDelegates() {
    when(history.orphanRunningRuns(15_000))
        .thenReturn(List.of(new OrphanLegacyRunRow(9L, 7L, LocalDate.parse("2026-06-01"))));
    assertThat(finalizer.finalizeOrphanRuns()).isEqualTo(1);
    verify(history, org.mockito.Mockito.times(LegacyCollectionRunFinalizer.LEGACY_JOB_TYPES.size()))
        .insertFailedLegacyJobIfAbsent(
            eq(9L),
            eq(7L),
            anyString(),
            eq(LocalDate.parse("2026-06-01")),
            eq(OrchestrationStates.REASON_ATTEMPT_LIMIT),
            anyString());
    verify(history).refreshLegacyRun(9L);

    TransactionTemplate emptyTx = mock(TransactionTemplate.class);
    when(emptyTx.execute(any())).thenReturn(null);
    LegacyCollectionRunFinalizer empty = new LegacyCollectionRunFinalizer(history, emptyTx);
    assertThat(empty.finalizeOrphanRuns()).isZero();

    when(history.orphanRunningRuns(15_000)).thenReturn(List.of());
    finalizer.tick();
  }
}

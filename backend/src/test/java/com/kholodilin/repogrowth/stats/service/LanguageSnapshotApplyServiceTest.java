package com.kholodilin.repogrowth.stats.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.LanguageBytes;
import com.kholodilin.collector.contracts.CollectorProtocol.LanguageBytesObservation;
import com.kholodilin.repogrowth.stats.repository.LanguageSnapshotRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LanguageSnapshotApplyServiceTest {
  private static final Instant AT = Instant.parse("2026-06-01T12:00:00Z");

  @Mock LanguageSnapshotRepository snapshots;
  LanguageSnapshotApplyService service;

  @BeforeEach
  void setUp() {
    service = new LanguageSnapshotApplyService(snapshots, Clock.fixed(AT, ZoneOffset.UTC));
  }

  @Test
  void successPersistsSnapshotItemsAndState() {
    var observation =
        new LanguageBytesObservation(
            List.of(new LanguageBytes("Java", 100L), new LanguageBytes("Go", 40L)));
    when(snapshots.insertSnapshotIfAbsent(9L, "obs-1", AT, false)).thenReturn(Optional.of(55L));

    service.applySuccess(9L, "obs-1", AT, observation);

    verify(snapshots).insertItems(eq(55L), anyList());
    verify(snapshots).recordSuccess(9L, 55L, AT);
  }

  @Test
  void emptySuccessStoresHeaderWithoutItems() {
    when(snapshots.insertSnapshotIfAbsent(9L, "obs-empty", AT, true)).thenReturn(Optional.of(56L));

    service.applySuccess(9L, "obs-empty", AT, LanguageBytesObservation.empty());

    verify(snapshots, never()).insertItems(any(Long.class), anyList());
    verify(snapshots).recordSuccess(9L, 56L, AT);
  }

  @Test
  void duplicateObservationIsIdempotent() {
    var observation = new LanguageBytesObservation(List.of(new LanguageBytes("Rust", 1L)));
    when(snapshots.insertSnapshotIfAbsent(9L, "obs-dup", AT, false)).thenReturn(Optional.empty());

    service.applySuccess(9L, "obs-dup", AT, observation);

    verify(snapshots, never()).insertItems(any(Long.class), anyList());
    verify(snapshots, never()).recordSuccess(any(Long.class), any(Long.class), any());
  }

  @Test
  void failureUpdatesStateWithoutTouchingSnapshots() {
    service.applyFailure(9L, AT, "SOURCE_UNAVAILABLE", "down");

    verify(snapshots).recordFailure(9L, AT, "SOURCE_UNAVAILABLE", "down");
    verify(snapshots, never()).insertSnapshotIfAbsent(any(Long.class), any(), any(), eq(true));
  }

  @Test
  void failureUsesClockWhenAttemptMissing() {
    assertThatCode(() -> service.applyFailure(9L, null, "X", "y")).doesNotThrowAnyException();
    verify(snapshots).recordFailure(9L, AT, "X", "y");
  }
}

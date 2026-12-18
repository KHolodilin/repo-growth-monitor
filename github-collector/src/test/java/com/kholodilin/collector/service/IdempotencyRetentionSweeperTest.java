package com.kholodilin.collector.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.repository.InMemoryPersistenceStore;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class IdempotencyRetentionSweeperTest {
  @Test
  void purgeExpiredDelegatesToTheStore() {
    InMemoryPersistenceStore store = mock(InMemoryPersistenceStore.class);
    Clock clock = Clock.fixed(Instant.parse("2026-06-01T00:00:00Z"), ZoneOffset.UTC);
    when(store.purgeExpired(any())).thenReturn(0, 3);
    IdempotencyRetentionSweeper sweeper = new IdempotencyRetentionSweeper(store, clock);

    sweeper.purgeExpired();
    sweeper.purgeExpired();

    verify(store, org.mockito.Mockito.times(2)).purgeExpired(clock.instant());
  }
}

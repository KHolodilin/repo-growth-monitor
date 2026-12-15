package com.kholodilin.collector.service;

import com.kholodilin.collector.repository.InMemoryPersistenceStore;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Periodically frees expired terminal idempotency rows without touching live PROCESSING. */
@Service
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
public final class IdempotencyRetentionSweeper {
  private final InMemoryPersistenceStore store;
  private final Clock clock;

  @Scheduled(fixedDelayString = "${collector.idempotency.purge-interval:60000}")
  public void purgeExpired() {
    int removed = store.purgeExpired(clock.instant());
    if (removed > 0) {
      log.info("Purged {} expired collector idempotency records", removed);
    }
  }
}

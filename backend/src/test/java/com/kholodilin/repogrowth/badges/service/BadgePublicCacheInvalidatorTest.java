package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import com.kholodilin.repogrowth.badges.model.BadgeSvgCacheKey;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.CachedSvg;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class BadgePublicCacheInvalidatorTest {
  @AfterEach
  void clearSynchronization() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @Test
  void invalidatesImmediatelyWithoutTransaction() {
    LoadingCache<BadgeSvgCacheKey, CachedSvg> cache = cache();
    AtomicLong revision = new AtomicLong(1L);
    BadgeSvgCacheKey key = new BadgeSvgCacheKey("badge", BadgeTheme.LIGHT, Period.D30, 2L, 1L);
    cache.put(key, new CachedSvg("<svg/>", "etag"));

    new BadgePublicCacheInvalidator(cache, revision).afterCommit(List.of("badge"));

    assertThat(cache.getIfPresent(key)).isNull();
    assertThat(revision).hasValue(2L);
  }

  @Test
  void waitsForCommitAndDoesNothingForRollbackOrEmptyInput() {
    LoadingCache<BadgeSvgCacheKey, CachedSvg> cache = cache();
    AtomicLong revision = new AtomicLong(1L);
    BadgeSvgCacheKey key = new BadgeSvgCacheKey("badge", BadgeTheme.LIGHT, Period.D30, 2L, 1L);
    cache.put(key, new CachedSvg("<svg/>", "etag"));
    BadgePublicCacheInvalidator invalidator = new BadgePublicCacheInvalidator(cache, revision);

    invalidator.afterCommit(List.of());
    TransactionSynchronizationManager.initSynchronization();
    invalidator.afterCommit(List.of("badge"));
    assertThat(cache.getIfPresent(key)).isNotNull();
    assertThat(revision).hasValue(1L);

    TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCommit());
    assertThat(cache.getIfPresent(key)).isNull();
    assertThat(revision).hasValue(2L);
  }

  private static LoadingCache<BadgeSvgCacheKey, CachedSvg> cache() {
    return Caffeine.newBuilder().build(key -> new CachedSvg("<generated/>", "generated"));
  }
}

package com.kholodilin.repogrowth.badges.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.badges.model.BadgeKitBlock;
import com.kholodilin.repogrowth.badges.model.BadgeKitRecord;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

class BadgeRepositoryIT extends AbstractPostgresTest {

  private static final long OWNER_ID = 9001L;

  @Autowired BadgeJdbcRepository badges;
  @Autowired BadgeKitJdbcRepository kits;
  @Autowired BadgeAnalyticsJdbcRepository analytics;
  @Autowired JdbcClient jdbc;

  @BeforeEach
  void clean() {
    wipeRepositoryData(jdbc);
  }

  @Test
  void migrationTablesExist() {
    for (String table : List.of("badge", "badge_kit", "badge_kit_block", "badge_daily_stat")) {
      Integer one =
          jdbc.sql(
                  """
                  SELECT 1 FROM information_schema.tables
                  WHERE table_schema = 'public' AND table_name = ?
                  """)
              .param(table)
              .query(Integer.class)
              .optional()
              .orElse(null);
      assertThat(one).as("table %s", table).isEqualTo(1);
    }
  }

  @Test
  void insertAndFindByPublicId() {
    BadgeRecord inserted =
        badges.insert(
            "pub-badge-1",
            OWNER_ID,
            null,
            null,
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            "30d",
            "{}",
            true);
    assertThat(inserted.id()).isPositive();
    assertThat(inserted.publicId()).isEqualTo("pub-badge-1");
    assertThat(inserted.version()).isZero();
    assertThat(inserted.loadCount()).isZero();

    Optional<BadgeRecord> found = badges.findByPublicId("pub-badge-1");
    assertThat(found).isPresent();
    assertThat(found.get().id()).isEqualTo(inserted.id());
    assertThat(badges.findByPublicId("missing")).isEmpty();
  }

  @Test
  void optimisticLockConflictReturnsEmpty() {
    BadgeRecord inserted =
        badges.insert(
            "pub-lock",
            OWNER_ID,
            null,
            null,
            BadgeType.REPOSITORY,
            BadgeTheme.DARK,
            "7d",
            "{\"x\":1}",
            true);
    assertThat(inserted.version()).isZero();

    Optional<BadgeRecord> ok =
        badges.update(inserted.id(), 0L, BadgeTheme.LIGHT, "30d", "{}", null);
    assertThat(ok).isPresent();
    assertThat(ok.get().version()).isEqualTo(1L);
    assertThat(ok.get().theme()).isEqualTo(BadgeTheme.LIGHT);

    Optional<BadgeRecord> conflict =
        badges.update(inserted.id(), 0L, BadgeTheme.AUTO, "90d", "{}", null);
    assertThat(conflict).isEmpty();
    assertThat(badges.findById(inserted.id()).orElseThrow().version()).isEqualTo(1L);
  }

  @Test
  void concurrentLoadAndClickIncrementsAreAtomic() throws Exception {
    BadgeRecord inserted =
        badges.insert(
            "pub-counters",
            OWNER_ID,
            null,
            null,
            BadgeType.VIEW_COUNTER,
            BadgeTheme.LIGHT,
            "30d",
            "{}",
            true);
    long id = inserted.id();
    int threads = 8;
    int perThread = 25;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch start = new CountDownLatch(1);
    CountDownLatch done = new CountDownLatch(threads);
    AtomicInteger failures = new AtomicInteger();
    for (int t = 0; t < threads; t++) {
      final boolean loads = t % 2 == 0;
      pool.submit(() -> {
        try {
          start.await(5, TimeUnit.SECONDS);
          for (int i = 0; i < perThread; i++) {
            if (loads) {
              badges.incrementLoadCount(id);
            } else {
              badges.incrementClickCount(id);
            }
          }
        } catch (Exception ex) {
          failures.incrementAndGet();
        } finally {
          done.countDown();
        }
      });
    }
    start.countDown();
    assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
    pool.shutdownNow();
    assertThat(failures.get()).isZero();

    BadgeRecord after = badges.findById(id).orElseThrow();
    // Half the threads (4) do loads, half do clicks.
    assertThat(after.loadCount()).isEqualTo(4L * perThread);
    assertThat(after.clickCount()).isEqualTo(4L * perThread);
  }

  @Test
  void kitReplaceBlocksRollsBackOnConflict() {
    BadgeKitRecord kit = kits.insert("kit-tx", OWNER_ID, BadgeTheme.LIGHT, "30d", "{}", true);
    BadgeRecord badgeA =
        badges.insert(
            "block-a",
            OWNER_ID,
            null,
            kit.id(),
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            "30d",
            "{}",
            true);
    BadgeRecord badgeB =
        badges.insert(
            "block-b",
            OWNER_ID,
            null,
            kit.id(),
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            "30d",
            "{}",
            true);
    kits.insertBlock(kit.id(), badgeA.id(), 0, true);
    kits.insertBlock(kit.id(), badgeB.id(), 1, true);
    assertThat(kits.listBlocks(kit.id())).hasSize(2);

    // Duplicate (kit_id, badge_id) after DELETE should abort the @Transactional replace.
    assertThatThrownBy(() ->
            kits.replaceBlocks(
                kit.id(),
                List.of(
                    new BadgeKitBlock(kit.id(), badgeA.id(), 0, true),
                    new BadgeKitBlock(kit.id(), badgeA.id(), 1, false))))
        .isInstanceOf(DataIntegrityViolationException.class);

    List<BadgeKitBlock> restored = kits.listBlocks(kit.id());
    assertThat(restored).hasSize(2);
    assertThat(restored)
        .extracting(BadgeKitBlock::badgeId)
        .containsExactlyInAnyOrder(badgeA.id(), badgeB.id());
  }

  @Test
  void dailyStatsUpsertIncrementsLoadsAndClicks() {
    BadgeRecord badge =
        badges.insert(
            "pub-stats",
            OWNER_ID,
            null,
            null,
            BadgeType.PORTFOLIO_GROWTH,
            BadgeTheme.LIGHT,
            "90d",
            "{}",
            true);
    LocalDate day = LocalDate.of(2024, 6, 1);
    analytics.incrementLoads(badge.id(), day);
    analytics.incrementLoads(badge.id(), day);
    analytics.incrementClicks(badge.id(), day);
    analytics.incrementClicks(badge.id(), day);
    analytics.incrementClicks(badge.id(), day);

    List<BadgeAnalyticsJdbcRepository.DailyAggregate> rows = analytics.range(badge.id(), day, day);
    assertThat(rows).hasSize(1);
    assertThat(rows.getFirst().loads()).isEqualTo(2L);
    assertThat(rows.getFirst().clicks()).isEqualTo(3L);
  }
}

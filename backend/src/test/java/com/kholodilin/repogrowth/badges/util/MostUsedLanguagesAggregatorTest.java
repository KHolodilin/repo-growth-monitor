package com.kholodilin.repogrowth.badges.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.render.LanguageShareItem;
import com.kholodilin.repogrowth.badges.model.render.LanguagesBadgeStatus;
import com.kholodilin.repogrowth.badges.model.render.MostUsedLanguagesData;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageBytes;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageSnapshot;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class MostUsedLanguagesAggregatorTest {
  private static final Instant NOW = Instant.parse("2026-12-11T12:00:00Z");
  private static final Duration STALE = Duration.ofHours(48);

  /** Eight-language control aggregate split across three repositories. */
  private static List<RepositoryLanguageSnapshot> controlSnapshots() {
    return List.of(
        snap(
            1,
            NOW.minusSeconds(60),
            row("TypeScript", 300_000),
            row("Java", 150_000),
            row("CSS", 40_000)),
        snap(
            2,
            NOW.minusSeconds(120),
            row("TypeScript", 150_000),
            row("Python", 120_000),
            row("HTML", 60_000),
            row("Dockerfile", 20_000)),
        snap(
            3,
            NOW.minusSeconds(30),
            row("Java", 50_000),
            row("JavaScript", 80_000),
            row("Shell", 30_000)));
  }

  @Test
  void sumsBytesAcrossRepositoriesAndRanksTopThreeWithOther() {
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(controlSnapshots(), 3, 3, NOW, STALE);

    assertThat(data.languages())
        .extracting(LanguageShareItem::name)
        .containsExactly("TypeScript", "Java", "Python");
    assertThat(data.languages())
        .extracting(LanguageShareItem::bytes)
        .containsExactly(450_000L, 200_000L, 120_000L);
    assertThat(data.languages())
        .extracting(LanguageShareItem::hundredths)
        .containsExactly(4500, 2000, 1200);
    assertThat(data.other().name()).isEqualTo("Other");
    assertThat(data.other().bytes()).isEqualTo(230_000L);
    assertThat(data.other().hundredths()).isEqualTo(2300);
    assertThat(data.other().share()).isEqualTo(0.23);
    assertThat(data.status()).isEqualTo(LanguagesBadgeStatus.COMPLETE);
    assertThat(data.coveredRepositories()).isEqualTo(3);
    assertThat(data.eligibleRepositories()).isEqualTo(3);
    assertThat(data.stale()).isFalse();
  }

  @Test
  void topFiveAddsRowsAndShrinksOther() {
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(controlSnapshots(), 3, 5, NOW, STALE);
    assertThat(data.languages())
        .extracting(LanguageShareItem::hundredths)
        .containsExactly(4500, 2000, 1200, 800, 600);
    assertThat(data.other().hundredths()).isEqualTo(900);
  }

  @Test
  void topTenShowsActualLanguagesWithoutOtherOrEmptyRows() {
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(controlSnapshots(), 3, 10, NOW, STALE);
    assertThat(data.languages()).hasSize(8);
    assertThat(data.other()).isNull();
  }

  @Test
  void switchingTopNeverChangesRetainedShares() {
    List<RepositoryLanguageSnapshot> awkward =
        List.of(
            snap(
                1,
                NOW,
                row("A", 1),
                row("B", 1),
                row("C", 1),
                row("D", 1),
                row("E", 1),
                row("F", 1),
                row("G", 1)));
    List<LanguageShareItem> three =
        MostUsedLanguagesAggregator.aggregate(awkward, 1, 3, NOW, STALE).languages();
    List<LanguageShareItem> five =
        MostUsedLanguagesAggregator.aggregate(awkward, 1, 5, NOW, STALE).languages();
    List<LanguageShareItem> ten =
        MostUsedLanguagesAggregator.aggregate(awkward, 1, 10, NOW, STALE).languages();

    for (int i = 0; i < three.size(); i++) {
      assertThat(three.get(i).hundredths())
          .isEqualTo(five.get(i).hundredths())
          .isEqualTo(ten.get(i).hundredths());
    }
    int shownThree = three.stream().mapToInt(LanguageShareItem::hundredths).sum();
    MostUsedLanguagesData topThree =
        MostUsedLanguagesAggregator.aggregate(awkward, 1, 3, NOW, STALE);
    assertThat(shownThree + topThree.other().hundredths()).isEqualTo(SharePercentages.WHOLE);
    int allTen = ten.stream().mapToInt(LanguageShareItem::hundredths).sum();
    assertThat(allTen).isEqualTo(SharePercentages.WHOLE);
  }

  @Test
  void breaksByteTiesByLanguageName() {
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(
            List.of(snap(1, NOW, row("Zig", 10), row("Go", 10), row("Ada", 10), row("Rust", 40))),
            1,
            10,
            NOW,
            STALE);
    assertThat(data.languages())
        .extracting(LanguageShareItem::name)
        .containsExactly("Rust", "Ada", "Go", "Zig");
  }

  @Test
  void ignoresNonPositiveBytesAndBlankNames() {
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(
            List.of(
                snap(
                    1,
                    NOW,
                    row("Java", 5),
                    row("Ghost", 0),
                    row(" ", 99),
                    row(null, 99),
                    row("Neg", -3))),
            1,
            3,
            NOW,
            STALE);
    assertThat(data.languages()).extracting(LanguageShareItem::name).containsExactly("Java");
    assertThat(data.languages().getFirst().hundredths()).isEqualTo(10_000);
  }

  @Test
  void usesStableLanguageColorsAndNeutralOther() {
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(controlSnapshots(), 3, 3, NOW, STALE);
    assertThat(data.languages().getFirst().color()).isEqualTo(LanguageColors.color("TypeScript"));
    assertThat(data.other().color()).isEqualTo(LanguageColors.color(null));
  }

  @Test
  void overflowingSumsSaturateBytesButKeepExactShares() {
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(
            List.of(
                snap(1, NOW, row("Java", Long.MAX_VALUE), row("Go", Long.MAX_VALUE)),
                snap(2, NOW, row("Java", Long.MAX_VALUE), row("Go", 1))),
            2,
            3,
            NOW,
            STALE);
    assertThat(data.languages().getFirst().name()).isEqualTo("Java");
    assertThat(data.languages().getFirst().bytes()).isEqualTo(Long.MAX_VALUE);
    assertThat(data.languages().getFirst().hundredths()).isEqualTo(6667);
    assertThat(data.languages().get(1).hundredths()).isEqualTo(3333);
  }

  @Test
  void tinyPositiveShareStaysVisibleAsZeroHundredths() {
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(
            List.of(snap(1, NOW, row("Java", 10_000_000_000L), row("Brainfuck", 1))),
            1,
            3,
            NOW,
            STALE);
    LanguageShareItem tiny = data.languages().get(1);
    assertThat(tiny.bytes()).isEqualTo(1L);
    assertThat(tiny.hundredths()).isZero();
    assertThat(tiny.share()).isGreaterThan(0.0);
  }

  @Test
  void noEligibleRepositoriesIsEmptyWithoutCoverage() {
    MostUsedLanguagesData data = MostUsedLanguagesAggregator.aggregate(List.of(), 0, 3, NOW, STALE);
    assertThat(data.status()).isEqualTo(LanguagesBadgeStatus.EMPTY);
    assertThat(data.eligibleRepositories()).isZero();
    assertThat(data.languages()).isEmpty();
  }

  @Test
  void missingSnapshotsAreCollectingNotZero() {
    MostUsedLanguagesData data = MostUsedLanguagesAggregator.aggregate(List.of(), 4, 3, NOW, STALE);
    assertThat(data.status()).isEqualTo(LanguagesBadgeStatus.COLLECTING);
    assertThat(data.coveredRepositories()).isZero();
    assertThat(data.eligibleRepositories()).isEqualTo(4);
    assertThat(data.oldestObservedAt()).isNull();
    assertThat(data.stale()).isFalse();
  }

  @Test
  void partialCoverageReportsXOfYAndKnownVolumeOnly() {
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(
            List.of(snap(1, NOW, row("Java", 100))), 3, 3, NOW, STALE);
    assertThat(data.status()).isEqualTo(LanguagesBadgeStatus.PARTIAL);
    assertThat(data.coveredRepositories()).isEqualTo(1);
    assertThat(data.eligibleRepositories()).isEqualTo(3);
    assertThat(data.languages().getFirst().hundredths()).isEqualTo(10_000);
  }

  @Test
  void zeroBytesWithMissingRepositoriesIsPartialNotConfirmedEmpty() {
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(List.of(emptySnap(1, NOW)), 2, 3, NOW, STALE);
    assertThat(data.status()).isEqualTo(LanguagesBadgeStatus.PARTIAL);
    assertThat(data.languages()).isEmpty();
  }

  @Test
  void successfulEmptySnapshotsCountAsCoveredAndConfirmEmpty() {
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(
            List.of(emptySnap(1, NOW), emptySnap(2, NOW)), 2, 3, NOW, STALE);
    assertThat(data.status()).isEqualTo(LanguagesBadgeStatus.EMPTY);
    assertThat(data.coveredRepositories()).isEqualTo(2);
    assertThat(data.other()).isNull();
  }

  @Test
  void staleWhenOldestUsedSnapshotExceedsThresholdAndCardDateIsOldest() {
    Instant old = NOW.minus(Duration.ofHours(49));
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(
            List.of(snap(1, NOW, row("Java", 5)), snap(2, old, row("Go", 5))), 2, 3, NOW, STALE);
    assertThat(data.stale()).isTrue();
    assertThat(data.status()).isEqualTo(LanguagesBadgeStatus.OUTDATED);
    assertThat(data.oldestObservedAt()).isEqualTo(old);
  }

  @Test
  void exactlyAtThresholdIsNotStale() {
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(
            List.of(snap(1, NOW.minus(STALE), row("Java", 5))), 1, 3, NOW, STALE);
    assertThat(data.stale()).isFalse();
    assertThat(data.status()).isEqualTo(LanguagesBadgeStatus.COMPLETE);
  }

  @Test
  void partialAndOutdatedCombine() {
    MostUsedLanguagesData data =
        MostUsedLanguagesAggregator.aggregate(
            List.of(snap(1, NOW.minus(Duration.ofDays(5)), row("Java", 5))), 2, 3, NOW, STALE);
    assertThat(data.status()).isEqualTo(LanguagesBadgeStatus.PARTIAL);
    assertThat(data.stale()).isTrue();
  }

  private static RepositoryLanguageBytes row(String language, long bytes) {
    return new RepositoryLanguageBytes(language, bytes);
  }

  private static RepositoryLanguageSnapshot snap(
      long repo, Instant at, RepositoryLanguageBytes... rows) {
    return new RepositoryLanguageSnapshot(repo, repo, "obs-" + repo, at, false, at, List.of(rows));
  }

  private static RepositoryLanguageSnapshot emptySnap(long repo, Instant at) {
    return new RepositoryLanguageSnapshot(repo, repo, "obs-" + repo, at, true, at, List.of());
  }
}

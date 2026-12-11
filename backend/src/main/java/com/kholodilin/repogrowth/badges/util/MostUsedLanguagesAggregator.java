package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.render.LanguageShareItem;
import com.kholodilin.repogrowth.badges.model.render.LanguagesBadgeStatus;
import com.kholodilin.repogrowth.badges.model.render.MostUsedLanguagesData;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageBytes;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageSnapshot;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure language-bytes aggregation for the Most used languages badge: sums bytes across the given
 * latest-success snapshots, ranks by bytes (then name), and folds the tail beyond Top N into Other.
 * Missing snapshots are never counted as zero bytes; coverage reports them as Partial or
 * Collecting.
 */
public final class MostUsedLanguagesAggregator {
  public static final String OTHER = "Other";

  private MostUsedLanguagesAggregator() {}

  /**
   * @param snapshots latest successful snapshots of eligible repositories only
   * @param eligibleRepositories count of eligible repositories (coverage denominator)
   */
  public static MostUsedLanguagesData aggregate(
      Collection<RepositoryLanguageSnapshot> snapshots,
      int eligibleRepositories,
      int topCount,
      Instant now,
      Duration staleAfter) {
    if (eligibleRepositories <= 0) {
      return MostUsedLanguagesData.empty();
    }
    Accumulated accumulated = accumulate(snapshots);
    int covered = Math.min(snapshots.size(), eligibleRepositories);
    boolean stale = isStale(accumulated.oldest(), now, staleAfter);
    List<Map.Entry<String, BigInteger>> ranked = rank(accumulated.sums());
    BigInteger total = totalOf(ranked);
    LanguagesBadgeStatus status = status(covered, eligibleRepositories, total, stale);
    if (ranked.isEmpty()) {
      return new MostUsedLanguagesData(
          List.of(), null, covered, eligibleRepositories, status, stale, accumulated.oldest());
    }
    return withShares(
        ranked,
        total,
        topCount,
        covered,
        eligibleRepositories,
        status,
        stale,
        accumulated.oldest());
  }

  private static Accumulated accumulate(Collection<RepositoryLanguageSnapshot> snapshots) {
    Map<String, BigInteger> sums = new HashMap<>();
    Instant oldest = null;
    for (RepositoryLanguageSnapshot snapshot : snapshots) {
      oldest = olderOf(oldest, snapshot.observedAt());
      addPositiveBytes(sums, snapshot.bytesByLanguage());
    }
    return new Accumulated(sums, oldest);
  }

  private static Instant olderOf(Instant current, Instant candidate) {
    if (current == null || candidate.isBefore(current)) {
      return candidate;
    }
    return current;
  }

  private static void addPositiveBytes(
      Map<String, BigInteger> sums, List<RepositoryLanguageBytes> rows) {
    for (RepositoryLanguageBytes row : rows) {
      if (row.language() != null && !row.language().isBlank() && row.bytes() > 0) {
        sums.merge(row.language(), BigInteger.valueOf(row.bytes()), BigInteger::add);
      }
    }
  }

  private static boolean isStale(Instant oldest, Instant now, Duration staleAfter) {
    return oldest != null && Duration.between(oldest, now).compareTo(staleAfter) > 0;
  }

  private static BigInteger totalOf(List<Map.Entry<String, BigInteger>> ranked) {
    return ranked.stream().map(Map.Entry::getValue).reduce(BigInteger.ZERO, BigInteger::add);
  }

  private static MostUsedLanguagesData withShares(
      List<Map.Entry<String, BigInteger>> ranked,
      BigInteger total,
      int topCount,
      int covered,
      int eligibleRepositories,
      LanguagesBadgeStatus status,
      boolean stale,
      Instant oldest) {
    int[] hundredths =
        SharePercentages.hundredths(ranked.stream().map(Map.Entry::getValue).toList());
    int shown = Math.min(Math.max(topCount, 1), ranked.size());
    List<LanguageShareItem> top = new ArrayList<>(shown);
    for (int i = 0; i < shown; i++) {
      top.add(item(ranked.get(i).getKey(), ranked.get(i).getValue(), total, hundredths[i]));
    }
    return new MostUsedLanguagesData(
        top,
        otherShare(ranked, hundredths, shown, total),
        covered,
        eligibleRepositories,
        status,
        stale,
        oldest);
  }

  private static LanguageShareItem otherShare(
      List<Map.Entry<String, BigInteger>> ranked, int[] hundredths, int shown, BigInteger total) {
    if (shown >= ranked.size()) {
      return null;
    }
    BigInteger tailBytes = BigInteger.ZERO;
    int tailHundredths = 0;
    for (int i = shown; i < ranked.size(); i++) {
      tailBytes = tailBytes.add(ranked.get(i).getValue());
      tailHundredths += hundredths[i];
    }
    return item(OTHER, tailBytes, total, tailHundredths);
  }

  private static List<Map.Entry<String, BigInteger>> rank(Map<String, BigInteger> sums) {
    List<Map.Entry<String, BigInteger>> ranked = new ArrayList<>(sums.entrySet());
    ranked.sort(
        Comparator.<Map.Entry<String, BigInteger>, BigInteger>comparing(Map.Entry::getValue)
            .reversed()
            .thenComparing(Map.Entry::getKey));
    return ranked;
  }

  private static LanguagesBadgeStatus status(
      int covered, int eligible, BigInteger total, boolean stale) {
    if (covered == 0) {
      return LanguagesBadgeStatus.COLLECTING;
    }
    if (covered < eligible) {
      return LanguagesBadgeStatus.PARTIAL;
    }
    if (total.signum() == 0) {
      return LanguagesBadgeStatus.EMPTY;
    }
    return stale ? LanguagesBadgeStatus.OUTDATED : LanguagesBadgeStatus.COMPLETE;
  }

  private static LanguageShareItem item(
      String name, BigInteger bytes, BigInteger total, int hundredths) {
    String color = OTHER.equals(name) ? LanguageColors.color(null) : LanguageColors.color(name);
    double share =
        new BigDecimal(bytes).divide(new BigDecimal(total), MathContext.DECIMAL64).doubleValue();
    return new LanguageShareItem(name, color, saturate(bytes), share, hundredths);
  }

  private static long saturate(BigInteger value) {
    return value.bitLength() > 63 ? Long.MAX_VALUE : value.longValue();
  }

  private record Accumulated(Map<String, BigInteger> sums, Instant oldest) {}
}

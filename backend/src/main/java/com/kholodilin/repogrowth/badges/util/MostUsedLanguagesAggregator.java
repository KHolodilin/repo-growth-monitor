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
    Map<String, BigInteger> sums = new HashMap<>();
    Instant oldest = null;
    for (RepositoryLanguageSnapshot snapshot : snapshots) {
      if (oldest == null || snapshot.observedAt().isBefore(oldest)) {
        oldest = snapshot.observedAt();
      }
      for (RepositoryLanguageBytes row : snapshot.bytesByLanguage()) {
        if (row.language() != null && !row.language().isBlank() && row.bytes() > 0) {
          sums.merge(row.language(), BigInteger.valueOf(row.bytes()), BigInteger::add);
        }
      }
    }
    int covered = Math.min(snapshots.size(), eligibleRepositories);
    boolean stale = oldest != null && Duration.between(oldest, now).compareTo(staleAfter) > 0;
    List<Map.Entry<String, BigInteger>> ranked = rank(sums);
    BigInteger total =
        ranked.stream().map(Map.Entry::getValue).reduce(BigInteger.ZERO, BigInteger::add);
    LanguagesBadgeStatus status = status(covered, eligibleRepositories, total, stale);
    if (ranked.isEmpty()) {
      return new MostUsedLanguagesData(
          List.of(), null, covered, eligibleRepositories, status, stale, oldest);
    }
    int[] hundredths =
        SharePercentages.hundredths(ranked.stream().map(Map.Entry::getValue).toList());
    int shown = Math.min(Math.max(topCount, 1), ranked.size());
    List<LanguageShareItem> top = new ArrayList<>(shown);
    for (int i = 0; i < shown; i++) {
      top.add(item(ranked.get(i).getKey(), ranked.get(i).getValue(), total, hundredths[i]));
    }
    LanguageShareItem other = null;
    if (shown < ranked.size()) {
      BigInteger tailBytes = BigInteger.ZERO;
      int tailHundredths = 0;
      for (int i = shown; i < ranked.size(); i++) {
        tailBytes = tailBytes.add(ranked.get(i).getValue());
        tailHundredths += hundredths[i];
      }
      other = item(OTHER, tailBytes, total, tailHundredths);
    }
    return new MostUsedLanguagesData(
        top, other, covered, eligibleRepositories, status, stale, oldest);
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
}

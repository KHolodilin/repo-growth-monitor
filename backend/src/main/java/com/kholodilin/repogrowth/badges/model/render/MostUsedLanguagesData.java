package com.kholodilin.repogrowth.badges.model.render;

import java.time.Instant;
import java.util.List;

/**
 * Aggregated language distribution for one badge snapshot.
 *
 * @param languages Top N languages in display order
 * @param other aggregated tail, or {@code null} when every language is shown
 * @param coveredRepositories eligible repositories with a stored successful snapshot (X)
 * @param eligibleRepositories eligible public repositories (Y)
 * @param oldestObservedAt oldest successful snapshot used, or {@code null} without data
 */
public record MostUsedLanguagesData(
    List<LanguageShareItem> languages,
    LanguageShareItem other,
    int coveredRepositories,
    int eligibleRepositories,
    LanguagesBadgeStatus status,
    boolean stale,
    Instant oldestObservedAt) {
  public MostUsedLanguagesData {
    languages = languages == null ? List.of() : List.copyOf(languages);
    status = status == null ? LanguagesBadgeStatus.COLLECTING : status;
  }

  public static MostUsedLanguagesData empty() {
    return new MostUsedLanguagesData(
        List.of(), null, 0, 0, LanguagesBadgeStatus.EMPTY, false, null);
  }
}

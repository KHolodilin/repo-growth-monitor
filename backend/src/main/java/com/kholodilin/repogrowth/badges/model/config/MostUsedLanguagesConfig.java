package com.kholodilin.repogrowth.badges.model.config;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import java.util.Set;

/**
 * Most used languages badge: automatic ranking of language bytes across the owner's eligible public
 * repositories. Only Top 3 / 5 / 10 are valid; legacy 4 / 6 do not apply to this type.
 */
public record MostUsedLanguagesConfig(int count, boolean showOwner) implements BadgeConfig {
  public static final int DEFAULT_COUNT = 3;
  public static final Set<Integer> COUNTS = Set.of(3, 5, 10);

  @Override
  public BadgeType type() {
    return BadgeType.MOST_USED_LANGUAGES;
  }

  public static MostUsedLanguagesConfig defaults() {
    return new MostUsedLanguagesConfig(DEFAULT_COUNT, true);
  }
}

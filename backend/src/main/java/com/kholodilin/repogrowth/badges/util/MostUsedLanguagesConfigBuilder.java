package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.config.MostUsedLanguagesConfig;

/** Builds {@link MostUsedLanguagesConfig} from admin request fields. */
public final class MostUsedLanguagesConfigBuilder {
  private MostUsedLanguagesConfigBuilder() {}

  public static MostUsedLanguagesConfig create(Integer topCount, Boolean showOwner) {
    return new MostUsedLanguagesConfig(
        topCount == null ? MostUsedLanguagesConfig.DEFAULT_COUNT : topCount,
        showOwner == null || showOwner);
  }
}

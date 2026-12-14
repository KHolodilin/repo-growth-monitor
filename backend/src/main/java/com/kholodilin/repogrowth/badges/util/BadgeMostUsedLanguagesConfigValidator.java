package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.config.MostUsedLanguagesConfig;
import com.kholodilin.repogrowth.common.api.ApiException;

/** Validates Most used languages badge config fields. */
public final class BadgeMostUsedLanguagesConfigValidator {
  private BadgeMostUsedLanguagesConfigValidator() {}

  public static void validate(MostUsedLanguagesConfig config, Long repositoryId) {
    if (repositoryId != null) {
      throw ApiException.validation("Most used languages badge must not bind a repository");
    }
    if (!MostUsedLanguagesConfig.COUNTS.contains(config.count())) {
      throw ApiException.validation("Languages top count must be 3, 5, or 10");
    }
  }
}

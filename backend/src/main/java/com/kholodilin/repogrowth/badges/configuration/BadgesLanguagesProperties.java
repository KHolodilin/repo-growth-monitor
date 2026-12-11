package com.kholodilin.repogrowth.badges.configuration;

import com.kholodilin.repogrowth.badges.model.LanguagesBadgeSettings;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code badges.languages.*}: Most used languages badge tuning. */
@ConfigurationProperties("badges.languages")
public record BadgesLanguagesProperties(Duration staleAfter) {
  public BadgesLanguagesProperties {
    staleAfter = staleAfter == null ? LanguagesBadgeSettings.DEFAULT_STALE_AFTER : staleAfter;
    if (staleAfter.isNegative() || staleAfter.isZero()) {
      throw new IllegalArgumentException("Positive badges.languages.stale-after required");
    }
  }

  public LanguagesBadgeSettings toSettings() {
    return new LanguagesBadgeSettings(staleAfter);
  }
}

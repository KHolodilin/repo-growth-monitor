package com.kholodilin.repogrowth.badges.model;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public enum BadgeMetric {
  STARS,
  FORKS,
  WATCHERS,
  UNIQUE_CONTRIBUTORS,
  VIEWS,
  VISITORS,
  CLONES,
  UNIQUE_CLONERS,
  REPOSITORIES,
  PROFILE_VIEWS,
  STARS_GAINED;

  private static final Set<BadgeMetric> STATS =
      Set.of(STARS, FORKS, WATCHERS, UNIQUE_CONTRIBUTORS, STARS_GAINED);
  private static final Set<BadgeMetric> TRAFFIC = Set.of(VIEWS, VISITORS, CLONES, UNIQUE_CLONERS);

  public boolean isStats() {
    return STATS.contains(this);
  }

  public boolean isTraffic() {
    return TRAFFIC.contains(this);
  }

  public boolean requiresTrafficPublication() {
    return isTraffic();
  }

  public boolean requiresStatsPublication() {
    return isStats();
  }

  public String label() {
    return switch (this) {
      case STARS -> "Stars";
      case FORKS -> "Forks";
      case WATCHERS -> "Watchers";
      case UNIQUE_CONTRIBUTORS -> "Unique Contributors";
      case VIEWS -> "Views";
      case VISITORS -> "Visitors";
      case CLONES -> "Clones";
      case UNIQUE_CLONERS -> "Unique Cloners";
      case REPOSITORIES -> "Repositories";
      case PROFILE_VIEWS -> "Profile views";
      case STARS_GAINED -> "Stars gained";
    };
  }

  public static Optional<BadgeMetric> tryParse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
    try {
      return Optional.of(BadgeMetric.valueOf(normalized));
    } catch (IllegalArgumentException ex) {
      return Optional.empty();
    }
  }

  public static BadgeMetric parse(String raw) {
    return tryParse(raw)
        .orElseThrow(() -> new IllegalArgumentException("Unsupported badge metric: " + raw));
  }
}

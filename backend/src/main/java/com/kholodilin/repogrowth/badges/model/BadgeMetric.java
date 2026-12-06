package com.kholodilin.repogrowth.badges.model;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public enum BadgeMetric {
  STARS("Stars"),
  FORKS("Forks"),
  WATCHERS("Watchers"),
  UNIQUE_CONTRIBUTORS("Unique Contributors"),
  VIEWS("Views"),
  VISITORS("Visitors"),
  CLONES("Clones"),
  UNIQUE_CLONERS("Unique Cloners"),
  REPOSITORIES("Repositories"),
  PROFILE_VIEWS("Profile views"),
  STARS_GAINED("Stars gained");

  private static final Set<BadgeMetric> STATS =
      Set.of(STARS, FORKS, WATCHERS, UNIQUE_CONTRIBUTORS, STARS_GAINED);
  private static final Set<BadgeMetric> TRAFFIC = Set.of(VIEWS, VISITORS, CLONES, UNIQUE_CLONERS);

  private final String label;

  BadgeMetric(String label) {
    this.label = label;
  }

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
    return label;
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

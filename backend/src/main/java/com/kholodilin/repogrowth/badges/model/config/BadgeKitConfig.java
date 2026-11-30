package com.kholodilin.repogrowth.badges.model.config;

/** Shared kit-level options. Block-specific settings live on each badge's {@link BadgeConfig}. */
public record BadgeKitConfig(
    boolean includeCompactProfile,
    boolean includeRepositoryTraffic,
    boolean includePortfolioGrowth,
    boolean includeTopRepositories,
    boolean showOwner) {

  public BadgeKitConfig {
    // defaults applied by factory when nulls come from partial updates
  }

  public static BadgeKitConfig defaults() {
    return new BadgeKitConfig(true, true, true, true, true);
  }
}

package com.kholodilin.repogrowth.badges.model.config;

import com.kholodilin.repogrowth.badges.model.BadgeType;

/** Typed configuration stored for a badge. Sealed by badge type. */
public sealed interface BadgeConfig
    permits ProfileBadgeConfig,
        RepositoryBadgeConfig,
        PortfolioGrowthConfig,
        TopRepositoriesConfig,
        ViewCounterConfig,
        MostUsedLanguagesConfig {

  BadgeType type();
}

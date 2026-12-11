package com.kholodilin.repogrowth.badges.model.render;

/** Marker for typed render payloads consumed by pure SVG renderers. */
public sealed interface BadgeRenderModel
    permits StatisticsCardModel,
        CompactBadgeModel,
        PortfolioGrowthModel,
        TopRepositoriesModel,
        ViewCounterModel,
        MostUsedLanguagesModel {}

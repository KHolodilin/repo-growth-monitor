package com.kholodilin.repogrowth.common.model.northstar;

import java.time.Instant;

/** One growth_event row for a seeded repository. */
public record NorthstarGrowthEvent(
    Instant eventAt,
    String category,
    String type,
    String title,
    String description,
    String url,
    String source,
    String externalId) {}

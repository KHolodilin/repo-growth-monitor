package com.kholodilin.repogrowth.badges.model;

import com.kholodilin.repogrowth.common.model.period.Period;

/** Cache identity for a rendered public SVG. */
public record BadgeSvgCacheKey(
    String publicId,
    BadgeTheme theme,
    Period period,
    long configVersion,
    long publicationRevision) {}

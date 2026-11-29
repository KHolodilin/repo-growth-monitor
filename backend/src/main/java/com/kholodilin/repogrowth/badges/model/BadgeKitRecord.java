package com.kholodilin.repogrowth.badges.model;

import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.Instant;

public record BadgeKitRecord(
    long id,
    String publicId,
    long ownerId,
    BadgeTheme theme,
    Period period,
    String configJson,
    boolean published,
    long version,
    Instant createdAt,
    Instant updatedAt) {}

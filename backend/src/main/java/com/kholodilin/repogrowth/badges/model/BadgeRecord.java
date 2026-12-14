package com.kholodilin.repogrowth.badges.model;

import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.Instant;

/** Persisted badge row. {@code configJson} is opaque storage; services parse typed config. */
public record BadgeRecord(
    long id,
    String publicId,
    long ownerId,
    Long repositoryId,
    Long kitId,
    BadgeType badgeType,
    BadgeTheme theme,
    Period period,
    String configJson,
    boolean published,
    long version,
    long loadCount,
    long clickCount,
    Instant createdAt,
    Instant updatedAt) {}

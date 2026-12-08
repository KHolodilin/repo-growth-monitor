package com.kholodilin.repogrowth.common.model.northstar;

import java.time.Instant;
import java.time.LocalDate;

/** One traffic_referrer_snapshot row for a seeded repository. */
public record NorthstarReferrerSnapshot(
    LocalDate snapshotDate, Instant snapshotAt, String referrer, int views, int uniqueVisitors) {}

package com.kholodilin.repogrowth.common.model.northstar;

import java.time.Instant;
import java.time.LocalDate;

/** One traffic_path_snapshot row for a seeded repository. */
public record NorthstarPathSnapshot(
    LocalDate snapshotDate,
    Instant snapshotAt,
    String path,
    String title,
    int views,
    int uniqueVisitors,
    boolean servicePath) {}

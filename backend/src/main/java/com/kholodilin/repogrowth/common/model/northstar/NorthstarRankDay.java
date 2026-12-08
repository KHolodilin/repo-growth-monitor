package com.kholodilin.repogrowth.common.model.northstar;

import java.time.Instant;
import java.time.LocalDate;

/** One successful search_run / topic_run day for a seeded definition. */
public record NorthstarRankDay(
    LocalDate businessDate, Instant snapshotAt, int totalCount, int position) {}

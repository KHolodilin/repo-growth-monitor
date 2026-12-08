package com.kholodilin.repogrowth.common.model.northstar;

import java.time.LocalDate;

/** One day of repository_daily_stats values for a seeded repository. */
public record NorthstarStatsDay(
    LocalDate statDate, int stars, int watchers, int forks, int openIssues, int contributors) {}

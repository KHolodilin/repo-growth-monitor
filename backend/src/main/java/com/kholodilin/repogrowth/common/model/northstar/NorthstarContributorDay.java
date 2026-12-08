package com.kholodilin.repogrowth.common.model.northstar;

import java.time.LocalDate;
import java.util.List;

/** Contributor headcount + login rows for one stats day. */
public record NorthstarContributorDay(LocalDate statDate, int contributors, List<String> logins) {}

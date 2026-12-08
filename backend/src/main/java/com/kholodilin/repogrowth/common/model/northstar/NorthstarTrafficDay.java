package com.kholodilin.repogrowth.common.model.northstar;

import java.time.LocalDate;

/** One day of traffic_daily values for a seeded repository. */
public record NorthstarTrafficDay(
    LocalDate trafficDate, int views, int uniqueVisitors, int clones, int uniqueCloners) {}

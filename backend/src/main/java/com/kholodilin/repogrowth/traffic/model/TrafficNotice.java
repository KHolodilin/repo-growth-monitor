package com.kholodilin.repogrowth.traffic.model;

import java.time.LocalDate;

/** Traffic-gap notice for a repository (owned by traffic, reused by portfolio JSON). */
public record TrafficNotice(String reason, LocalDate date, LocalDate lastTrafficDate) {}

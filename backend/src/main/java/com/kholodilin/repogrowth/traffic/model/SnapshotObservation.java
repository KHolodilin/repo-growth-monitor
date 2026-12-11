package com.kholodilin.repogrowth.traffic.model;

import java.time.LocalDate;

public record SnapshotObservation(
    LocalDate snapshotDate, String key, String title, int views, int uniqueVisitors) {}

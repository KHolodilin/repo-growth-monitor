package com.kholodilin.repogrowth.collection.model;

import java.time.LocalDate;

/** Active repository collection request schedule header. */
public record ActiveRequestScheduleRow(long id, LocalDate businessDate) {}

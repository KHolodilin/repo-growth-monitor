package com.kholodilin.repogrowth.badges.model.render;

import java.time.LocalDate;

/** Observed chart point — missing days are omitted, never zero-filled. */
public record ChartPoint(LocalDate date, long value) {}

package com.kholodilin.collector.model;

/** Mutable per-day traffic totals while merging views and clones series. */
public final class TrafficDayAccumulator {
  public Long views;
  public Long uniqueViews;
  public Long clones;
  public Long uniqueClones;
}

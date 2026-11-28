package com.kholodilin.repogrowth.traffic.model;

import java.util.List;

/** Plain traffic path-classification settings. */
public record TrafficSettings(List<String> servicePaths) {
  public TrafficSettings {
    servicePaths = servicePaths == null ? List.of() : List.copyOf(servicePaths);
  }
}

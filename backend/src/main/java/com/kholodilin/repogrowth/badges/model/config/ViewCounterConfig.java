package com.kholodilin.repogrowth.badges.model.config;

import com.kholodilin.repogrowth.badges.model.BadgeType;

public record ViewCounterConfig(String label) implements BadgeConfig {

  public ViewCounterConfig {
    if (label == null || label.isBlank()) {
      label = "Profile views";
    }
  }

  @Override
  public BadgeType type() {
    return BadgeType.VIEW_COUNTER;
  }

  public static ViewCounterConfig defaults() {
    return new ViewCounterConfig("Profile views");
  }
}

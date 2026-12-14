package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;

/** Builds {@link ViewCounterConfig} from admin request fields. */
public final class ViewCounterConfigBuilder {
  private ViewCounterConfigBuilder() {}

  public static ViewCounterConfig create(String viewCounterLabel) {
    return new ViewCounterConfig(viewCounterLabel);
  }
}

package com.kholodilin.repogrowth.common.config;

import org.springframework.boot.autoconfigure.condition.AnyNestedCondition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/** {@code rgm.mock.seed-demo=true} or legacy {@code rgm.mock.seed-northstar=true}. */
public final class DemoSeedEnabledCondition extends AnyNestedCondition {

  public DemoSeedEnabledCondition() {
    super(ConfigurationPhase.REGISTER_BEAN);
  }

  @ConditionalOnProperty(name = "rgm.mock.seed-demo", havingValue = "true")
  static final class SeedDemo {}

  @ConditionalOnProperty(name = "rgm.mock.seed-northstar", havingValue = "true")
  static final class SeedNorthstarLegacy {}
}

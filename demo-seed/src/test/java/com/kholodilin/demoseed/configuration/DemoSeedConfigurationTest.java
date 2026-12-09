package com.kholodilin.demoseed.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import org.junit.jupiter.api.Test;

class DemoSeedConfigurationTest {

  @Test
  void demoSeedClockIsSystemUtc() {
    Clock clock = new DemoSeedConfiguration().demoSeedClock();
    assertThat(clock).isEqualTo(Clock.systemUTC());
  }
}

package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AccessCheckSchedulingUnavailableTest {

  @Test
  void carriesMessage() {
    AccessCheckSchedulingUnavailable unavailable =
        new AccessCheckSchedulingUnavailable("Collector is not available to check GitHub access.");
    assertThat(unavailable).isInstanceOf(RuntimeException.class);
    assertThat(unavailable.getMessage())
        .isEqualTo("Collector is not available to check GitHub access.");
  }
}

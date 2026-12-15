package com.kholodilin.repogrowth.collection.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class RecoveryPropertiesTest {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner().withUserConfiguration(RecoveryBinding.class);

  @Configuration
  @EnableConfigurationProperties(RecoveryProperties.class)
  static class RecoveryBinding {}

  @Test
  void defaultsAndValidation() {
    var props = new RecoveryProperties(true, null, null, null, 0, 0, 0);
    assertThat(props.nodeInterval()).isEqualTo(Duration.ofSeconds(30));
    assertThat(props.minimumAge()).isEqualTo(Duration.ofMinutes(2));
    assertThat(props.stalledAfter()).isEqualTo(Duration.ofMinutes(25));
    assertThat(props.failureThreshold()).isEqualTo(3);
    assertThat(props.batchSize()).isEqualTo(20);
    assertThat(props.maximumAttempts()).isEqualTo(3);
    assertThat(props.toSettings().batchSize()).isEqualTo(20);
    assertThat(props.toSettings().enabled()).isTrue();
  }

  /** UT-01: enabled=true binds recovery settings; unset enabled defaults false (fail-closed). */
  @Test
  void bindsWhenEnabledAndDefaultsFailClosedWhenUnset() {
    runner
        .withPropertyValues(
            "rgm.orchestration.enabled=true",
            "rgm.credentials.enabled=true",
            "rgm.orchestration.recovery.enabled=true",
            "rgm.orchestration.recovery.stalled-after=25m",
            "rgm.orchestration.recovery.node-interval=30s",
            "rgm.orchestration.recovery.failure-threshold=3")
        .run(context -> {
          assertThat(context).hasNotFailed();
          var props = context.getBean(RecoveryProperties.class);
          assertThat(props.enabled()).isTrue();
          assertThat(props.stalledAfter()).isEqualTo(Duration.ofMinutes(25));
          assertThat(props.nodeInterval()).isEqualTo(Duration.ofSeconds(30));
          assertThat(props.failureThreshold()).isEqualTo(3);
          assertThat(props.toSettings().enabled()).isTrue();
        });

    runner.run(context -> {
      assertThat(context).hasNotFailed();
      var props = context.getBean(RecoveryProperties.class);
      assertThat(props.enabled()).isFalse();
      assertThat(props.toSettings().enabled()).isFalse();
    });
  }

  @Test
  void acceptsBoundaryValues() {
    var props =
        new RecoveryProperties(
            false, Duration.ofMillis(100), Duration.ZERO, Duration.ofMillis(100), 2, 1, 1);
    assertThat(props.nodeInterval()).isEqualTo(Duration.ofMillis(100));
    assertThat(props.failureThreshold()).isEqualTo(2);
    assertThat(props.batchSize()).isEqualTo(1);
    assertThat(props.maximumAttempts()).isEqualTo(1);

    var upper =
        new RecoveryProperties(
            true,
            Duration.ofSeconds(30),
            Duration.ofMinutes(2),
            Duration.ofMinutes(25),
            20,
            1000,
            10);
    assertThat(upper.failureThreshold()).isEqualTo(20);
    assertThat(upper.batchSize()).isEqualTo(1000);
    assertThat(upper.maximumAttempts()).isEqualTo(10);
  }

  @Test
  void rejectsInvalidPolicy() {
    assertThatThrownBy(() ->
            new RecoveryProperties(
                true, Duration.ofMillis(99), Duration.ZERO, Duration.ofMinutes(25), 3, 20, 3))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new RecoveryProperties(
                true,
                Duration.ofSeconds(30),
                Duration.ofMinutes(-1),
                Duration.ofMinutes(25),
                3,
                20,
                3))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new RecoveryProperties(
                true, Duration.ofSeconds(30), Duration.ZERO, Duration.ofSeconds(29), 3, 20, 3))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new RecoveryProperties(
                true, Duration.ofSeconds(30), Duration.ZERO, Duration.ofMinutes(25), 1, 20, 3))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new RecoveryProperties(
                true, Duration.ofSeconds(30), Duration.ZERO, Duration.ofMinutes(25), 21, 20, 3))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new RecoveryProperties(
                true, Duration.ofSeconds(30), Duration.ZERO, Duration.ofMinutes(25), 3, 1001, 3))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new RecoveryProperties(
                true, Duration.ofSeconds(30), Duration.ZERO, Duration.ofMinutes(25), 3, 20, 11))
        .isInstanceOf(IllegalArgumentException.class);
  }
}

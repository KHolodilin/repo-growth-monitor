package com.kholodilin.collector.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.util.RetryBackoff;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/**
 * Binding/override checks for retry jitter: absent → default 0.2; explicit 0 stays 0 and disables
 * randomization in {@link RetryBackoff}.
 */
class RetryJitterBindingTest {

  private final ApplicationContextRunner githubRunner =
      new ApplicationContextRunner().withUserConfiguration(GitHubBindingConfig.class);

  private final ApplicationContextRunner deliveryRunner =
      new ApplicationContextRunner().withUserConfiguration(DeliveryBindingConfig.class);

  @Configuration
  @EnableConfigurationProperties(GitHubClientProperties.class)
  static class GitHubBindingConfig {}

  @Configuration
  @EnableConfigurationProperties(DeliveryProperties.class)
  static class DeliveryBindingConfig {}

  @Test
  void githubRetryAbsentJitterUsesDefaultAndExplicitZeroIsPreserved() {
    githubRunner
        .withPropertyValues()
        .run(context -> {
          assertThat(context).hasNotFailed();
          var retry = context.getBean(GitHubClientProperties.class).retrySettings();
          assertThat(retry.jitter()).isEqualTo(0.2);
        });

    githubRunner
        .withPropertyValues("collector.github.retry.jitter=0")
        .run(context -> {
          assertThat(context).hasNotFailed();
          var retry = context.getBean(GitHubClientProperties.class).retrySettings();
          assertThat(retry.jitter()).isEqualTo(0.0);
          Duration delay =
              RetryBackoff.delay(
                  2, retry.initialDelay(), retry.maxDelay(), retry.multiplier(), retry.jitter());
          assertThat(delay)
              .isEqualTo(
                  RetryBackoff.delay(
                      2, retry.initialDelay(), retry.maxDelay(), retry.multiplier(), 0.0));
        });

    githubRunner
        .withPropertyValues("collector.github.retry.jitter=0.35")
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context.getBean(GitHubClientProperties.class).retrySettings().jitter())
              .isEqualTo(0.35);
        });

    githubRunner
        .withPropertyValues("collector.github.retry.jitter=-0.1")
        .run(context -> assertThat(context).hasFailed());

    githubRunner
        .withPropertyValues("collector.github.retry.max-attempts=0")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  void deliveryRetryAbsentJitterUsesDefaultAndExplicitZeroIsPreserved() {
    deliveryRunner
        .withPropertyValues("collector.delivery.enabled=false")
        .run(context -> {
          assertThat(context).hasNotFailed();
          var retry = context.getBean(DeliveryProperties.class).toSettings().retry();
          assertThat(retry.jitter()).isEqualTo(0.2);
        });

    deliveryRunner
        .withPropertyValues("collector.delivery.enabled=false", "collector.delivery.retry.jitter=0")
        .run(context -> {
          assertThat(context).hasNotFailed();
          var retry = context.getBean(DeliveryProperties.class).toSettings().retry();
          assertThat(retry.jitter()).isEqualTo(0.0);
        });

    deliveryRunner
        .withPropertyValues(
            "collector.delivery.enabled=false", "collector.delivery.retry.jitter=0.4")
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context.getBean(DeliveryProperties.class).toSettings().retry().jitter())
              .isEqualTo(0.4);
        });

    deliveryRunner
        .withPropertyValues(
            "collector.delivery.enabled=false", "collector.delivery.retry.jitter=1.5")
        .run(context -> assertThat(context).hasFailed());

    assertThatThrownBy(() -> new DeliveryProperties.Retry(0, null, null, 2.0, 0.2))
        .isInstanceOf(IllegalArgumentException.class);
  }
}

package com.kholodilin.collector.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.integration.credentials.CredentialCache;
import com.kholodilin.collector.integration.credentials.CredentialResolver;
import com.kholodilin.collector.integration.delivery.ResultDeliveryClient;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.DeliverySettings;
import com.kholodilin.collector.model.RetrySettings;
import com.kholodilin.collector.repository.JobQueue;
import com.kholodilin.collector.service.CredentialInvalidationService;
import com.kholodilin.collector.service.ResultDeliveryService;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

/** Bean factories and background loops for credential/delivery/http layers. */
class CollectorLayerConfigurationTest {
  private static final String TOKEN = "service-token-with-at-least-32-characters";

  @Test
  void credentialConfigurationRegistersResolverCacheAndInvalidation() {
    new ApplicationContextRunner()
        .withUserConfiguration(CollectorCredentialConfiguration.class)
        .withPropertyValues(
            "collector.credentials.enabled=true",
            "collector.credentials.allow-http=true",
            "collector.credentials.origins[0].origin=rgm",
            "collector.credentials.origins[0].endpoint=http://127.0.0.1:9/credentials",
            "collector.credentials.origins[0].service-token=" + TOKEN)
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context).hasSingleBean(CredentialSettings.class);
          assertThat(context).hasSingleBean(CredentialResolver.class);
          assertThat(context).hasSingleBean(CredentialCache.class);
          assertThat(context).hasSingleBean(CredentialInvalidationService.class);
        });
  }

  @Test
  void deliveryLoopStartsPollsThroughFailuresAndStops() throws Exception {
    ResultDeliveryService service = mock(ResultDeliveryService.class);
    AtomicInteger calls = new AtomicInteger();
    when(service.poll("collector-delivery"))
        .thenAnswer(invocation -> {
          if (calls.getAndIncrement() == 0) {
            throw new IllegalStateException("boom");
          }
          return false;
        });
    DeliverySettings delivery =
        new DeliverySettings(
            Duration.ofSeconds(60),
            Duration.ofMillis(20),
            new RetrySettings(1, Duration.ofSeconds(1), Duration.ofSeconds(1), 1, 0),
            List.of());
    SmartLifecycle loop =
        new CollectorDeliveryConfiguration().collectorDeliveryLoop(service, delivery);

    assertThat(loop.isRunning()).isFalse();
    loop.start();
    assertThat(loop.isRunning()).isTrue();
    for (int i = 0; i < 100 && calls.get() < 2; i++) {
      Thread.sleep(20);
    }
    assertThat(calls.get()).isGreaterThanOrEqualTo(2);
    loop.stop();
    assertThat(loop.isRunning()).isFalse();
    verify(service, times(calls.get())).poll("collector-delivery");
  }

  @Test
  void deliveryConfigurationBuildsClientAndServiceBeans() {
    CredentialSettings credentials =
        new CredentialSettings(
            Duration.ofHours(1),
            1,
            1,
            Duration.ofSeconds(1),
            Duration.ofMillis(50),
            Duration.ofMillis(50),
            List.of(
                new CredentialSettings.Origin(
                    "rgm", URI.create("http://127.0.0.1:9/credentials"), TOKEN)));
    JobQueue queue = mock(JobQueue.class);

    new ApplicationContextRunner()
        .withBean(JobQueue.class, () -> queue)
        .withBean(CredentialSettings.class, () -> credentials)
        .withUserConfiguration(CollectorDeliveryConfiguration.class)
        .withPropertyValues(
            "collector.delivery.enabled=true",
            "collector.runtime.enabled=true",
            "collector.credentials.enabled=true",
            "collector.delivery.allow-http=true",
            "collector.delivery.lease=60s",
            "collector.delivery.destinations[0].ref=rgm-results",
            "collector.delivery.destinations[0].origin=rgm",
            "collector.delivery.destinations[0].endpoint=http://127.0.0.1:9/results")
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context).hasSingleBean(DeliverySettings.class);
          assertThat(context).hasSingleBean(ResultDeliveryClient.class);
          assertThat(context).hasSingleBean(ResultDeliveryService.class);
          assertThat(context).hasSingleBean(SmartLifecycle.class);
        });
  }

  @Test
  void httpConfigurationRegistersInternalAndDenyFilterChains() {
    new WebApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                SecurityAutoConfiguration.class, ServletWebSecurityAutoConfiguration.class))
        .withUserConfiguration(HttpSecurityHarness.class, CollectorHttpConfiguration.class)
        .withBean(JsonMapper.class, () -> JsonMapper.builder().build())
        .withPropertyValues(
            "collector.runtime.enabled=true",
            "collector.http.enabled=true",
            "collector.http.deny-other-routes=true",
            "collector.http.clients[0].origin=rgm",
            "collector.http.clients[0].token=" + TOKEN)
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context.getBeansOfType(SecurityFilterChain.class)).hasSize(2);
        });
  }

  @Test
  void httpConfigurationCanImportCredentialInvalidationWhenCredentialsEnabled() {
    new WebApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                SecurityAutoConfiguration.class, ServletWebSecurityAutoConfiguration.class))
        .withUserConfiguration(HttpSecurityHarness.class, CollectorHttpConfiguration.class)
        .withBean(JsonMapper.class, () -> JsonMapper.builder().build())
        .withBean(
            CredentialInvalidationService.class, () -> mock(CredentialInvalidationService.class))
        .withPropertyValues(
            "collector.runtime.enabled=true",
            "collector.http.enabled=true",
            "collector.credentials.enabled=true",
            "collector.http.deny-other-routes=false",
            "collector.http.clients[0].origin=rgm",
            "collector.http.clients[0].token=" + TOKEN)
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context.getBeansOfType(SecurityFilterChain.class)).hasSize(1);
          assertThat(context)
              .hasSingleBean(
                  com.kholodilin.collector.controller.CredentialInvalidationController.class);
        });
  }

  @Configuration(proxyBeanMethods = false)
  static class HttpSecurityHarness {
    @Bean
    com.kholodilin.collector.service.CollectorAcceptanceService acceptance() {
      return mock(com.kholodilin.collector.service.CollectorAcceptanceService.class);
    }

    @Bean
    com.kholodilin.collector.service.CollectorJobMetrics metrics() {
      return new com.kholodilin.collector.service.CollectorJobMetrics();
    }

    @Bean
    com.kholodilin.collector.service.RecoveryService recovery() {
      return mock(com.kholodilin.collector.service.RecoveryService.class);
    }
  }
}

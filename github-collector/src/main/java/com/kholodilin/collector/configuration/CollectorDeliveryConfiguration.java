package com.kholodilin.collector.configuration;

import com.kholodilin.collector.integration.delivery.ResultDeliveryClient;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.DeliverySettings;
import com.kholodilin.collector.service.ResultDeliveryService;
import java.time.Clock;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
    name = {
      "collector.delivery.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
@EnableConfigurationProperties(DeliveryProperties.class)
@ComponentScan(
    basePackageClasses = {ResultDeliveryClient.class, ResultDeliveryService.class},
    useDefaultFilters = false,
    includeFilters =
        @ComponentScan.Filter(
            type = FilterType.ASSIGNABLE_TYPE,
            classes = {ResultDeliveryClient.class, ResultDeliveryService.class}))
@Slf4j
public class CollectorDeliveryConfiguration {
  static void requireLeaseExceedsTimeouts(
      DeliverySettings delivery, CredentialSettings credentials) {
    Duration timeouts = credentials.connectTimeout().plus(credentials.readTimeout()).plusSeconds(5);
    if (delivery.lease().compareTo(timeouts) <= 0) {
      throw new IllegalArgumentException("Delivery lease must exceed callback timeouts");
    }
  }

  @Bean
  DeliverySettings deliverySettings(DeliveryProperties properties, CredentialSettings credentials) {
    DeliverySettings delivery = properties.toSettings();
    requireLeaseExceedsTimeouts(delivery, credentials);
    return delivery;
  }

  @Bean
  @ConditionalOnMissingBean(Clock.class)
  Clock deliveryClock() {
    return Clock.systemUTC();
  }

  @Bean
  SmartLifecycle collectorDeliveryLoop(ResultDeliveryService service, DeliverySettings delivery) {
    return new CollectorBackgroundLoop(
        "collector-result-delivery",
        delivery.pollInterval(),
        () -> service.poll("collector-delivery"),
        log,
        "Collector delivery loop failed; continuing");
  }
}

package com.kholodilin.collector.configuration;

import com.github.benmanes.caffeine.cache.Ticker;
import com.kholodilin.collector.integration.credentials.CredentialCache;
import com.kholodilin.collector.integration.credentials.CredentialCacheReader;
import com.kholodilin.collector.integration.credentials.CredentialCacheStore;
import com.kholodilin.collector.integration.credentials.CredentialSecretFetcher;
import com.kholodilin.collector.integration.credentials.HttpCredentialResolver;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.service.CredentialInvalidationService;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "collector.credentials.enabled", havingValue = "true")
@EnableConfigurationProperties(CollectorCredentialProperties.class)
@ComponentScan(
    basePackageClasses = {
      CredentialCache.class,
      CredentialInvalidationService.class,
      HttpCredentialResolver.class
    },
    useDefaultFilters = false,
    includeFilters =
        @ComponentScan.Filter(
            type = FilterType.ASSIGNABLE_TYPE,
            classes = {
              CredentialCache.class,
              CredentialCacheStore.class,
              CredentialCacheReader.class,
              CredentialSecretFetcher.class,
              HttpCredentialResolver.class,
              CredentialInvalidationService.class
            }))
public class CollectorCredentialConfiguration {
  @Bean
  CredentialSettings credentialSettings(CollectorCredentialProperties properties) {
    return properties.toSettings();
  }

  @Bean
  @ConditionalOnMissingBean(Clock.class)
  Clock credentialClock() {
    return Clock.systemUTC();
  }

  @Bean
  Ticker caffeineTicker() {
    return Ticker.systemTicker();
  }
}

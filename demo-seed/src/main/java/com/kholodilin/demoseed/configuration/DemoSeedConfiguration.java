package com.kholodilin.demoseed.configuration;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Shared demo-seed beans (time source for schema wait / deadlines). */
@Configuration(proxyBeanMethods = false)
public class DemoSeedConfiguration {

  @Bean
  @ConditionalOnMissingBean(Clock.class)
  Clock demoSeedClock() {
    return Clock.systemUTC();
  }
}

package com.kholodilin.repogrowth.common.config;

import com.kholodilin.repogrowth.common.model.AppSettings;
import com.kholodilin.repogrowth.common.model.CollectionSettings;
import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

  @Bean
  AppSettings appSettings(AppProperties appProperties) {
    return appProperties.toSettings();
  }

  @Bean
  CollectionSettings collectionSettings(
      CollectionProperties properties,
      @Value("${rgm.planner.enabled:true}") boolean plannerRoleEnabled) {
    return properties.toSettings(plannerRoleEnabled);
  }

  @Bean
  Clock clock(AppSettings appSettings) {
    return Clock.system(ZoneId.of(appSettings.timezone()));
  }
}

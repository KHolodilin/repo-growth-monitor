package com.kholodilin.repogrowth.catalog.configuration;

import com.kholodilin.repogrowth.catalog.model.ActivitySettings;
import com.kholodilin.repogrowth.common.config.SearchProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CatalogSettingsConfiguration {
  @Bean
  ActivitySettings activitySettings(SearchProperties properties) {
    return new ActivitySettings(
        properties.activity().activeDays(), properties.activity().lowActivityDays());
  }
}

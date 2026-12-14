package com.kholodilin.repogrowth.search.configuration;

import com.kholodilin.repogrowth.common.config.SearchProperties;
import com.kholodilin.repogrowth.search.model.SearchRuntimeSettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SearchSettingsConfiguration {
  @Bean
  SearchRuntimeSettings searchRuntimeSettings(SearchProperties properties) {
    return new SearchRuntimeSettings(
        properties.workers(),
        properties.defaultResultLimit(),
        properties.enrichmentTtl(),
        properties.gapLookbackDays());
  }
}

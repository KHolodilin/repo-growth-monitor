package com.kholodilin.repogrowth.topics.configuration;

import com.kholodilin.repogrowth.common.config.SearchProperties;
import com.kholodilin.repogrowth.topics.model.TopicWatchSettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TopicSettingsConfiguration {
  @Bean
  TopicWatchSettings topicWatchSettings(SearchProperties properties) {
    return new TopicWatchSettings(properties.defaultResultLimit());
  }
}

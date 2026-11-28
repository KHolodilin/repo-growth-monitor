package com.kholodilin.repogrowth.administration.configuration;

import com.kholodilin.repogrowth.administration.model.PublicationSettings;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(PublicationProperties.class)
public class PublicationConfiguration {
  @Bean
  PublicationSettings publicationSettings(PublicationProperties properties) {
    return properties.toSettings();
  }
}

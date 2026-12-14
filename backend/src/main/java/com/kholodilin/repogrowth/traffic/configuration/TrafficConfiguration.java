package com.kholodilin.repogrowth.traffic.configuration;

import com.kholodilin.repogrowth.traffic.model.TrafficSettings;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(TrafficProperties.class)
public class TrafficConfiguration {
  @Bean
  TrafficSettings trafficSettings(TrafficProperties properties) {
    return properties.toSettings();
  }
}

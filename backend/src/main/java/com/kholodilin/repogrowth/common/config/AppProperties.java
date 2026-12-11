package com.kholodilin.repogrowth.common.config;

import com.kholodilin.repogrowth.common.model.AppSettings;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(String timezone, String baseUrl, String siteDomain) {
  public AppSettings toSettings() {
    return new AppSettings(timezone, baseUrl, siteDomain);
  }
}

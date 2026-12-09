package com.kholodilin.repogrowth.identity.config;

import com.kholodilin.repogrowth.identity.model.AuthSettings;
import com.kholodilin.repogrowth.identity.security.AuthProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import com.kholodilin.repogrowth.identity.util.AuthProviderRequirements;

@Configuration
@EnableConfigurationProperties(AuthProperties.class)
public class AuthConfig {

  @Bean
  public AuthProvider authProvider(AuthProperties properties) {
    AuthProvider provider = AuthProvider.parse(properties.provider());
    AuthProviderRequirements.validate(properties, provider);
    return provider;
  }

  @Bean
  AuthSettings authSettings(AuthProperties properties) {
    return properties.toSettings();
  }
}

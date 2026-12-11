package com.kholodilin.repogrowth.credentials.configuration;

import com.kholodilin.repogrowth.credentials.model.CredentialVaultSettings;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CredentialVaultProperties.class)
public class CredentialConfiguration {
  @Bean
  CredentialVaultSettings credentialVaultSettings(CredentialVaultProperties properties) {
    return properties.toSettings();
  }
}

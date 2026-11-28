package com.kholodilin.repogrowth.credentials.configuration;

import com.kholodilin.repogrowth.collection.configuration.GitHubBudgetProperties;
import com.kholodilin.repogrowth.collection.model.GitHubBudgetSettings;
import com.kholodilin.repogrowth.credentials.model.CredentialVaultSettings;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({CredentialVaultProperties.class, GitHubBudgetProperties.class})
public class CredentialConfiguration {
  @Bean
  CredentialVaultSettings credentialVaultSettings(CredentialVaultProperties properties) {
    return properties.toSettings();
  }

  @Bean
  GitHubBudgetSettings gitHubBudgetSettings(GitHubBudgetProperties properties) {
    return properties.toSettings();
  }
}

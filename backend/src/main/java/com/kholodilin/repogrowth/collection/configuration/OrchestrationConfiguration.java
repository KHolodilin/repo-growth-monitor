package com.kholodilin.repogrowth.collection.configuration;

import com.kholodilin.repogrowth.collection.model.GitHubBudgetSettings;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.common.config.CollectorSearchProperties;
import com.kholodilin.repogrowth.common.model.CollectorSearchSettings;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({
  OrchestrationProperties.class,
  RecoveryProperties.class,
  CollectorSearchProperties.class,
  GitHubBudgetProperties.class
})
public class OrchestrationConfiguration {
  @Bean
  OrchestrationSettings orchestrationSettings(OrchestrationProperties properties) {
    return properties.toSettings();
  }

  @Bean
  RecoverySettings recoverySettings(RecoveryProperties properties) {
    return properties.toSettings();
  }

  @Bean
  GitHubBudgetSettings gitHubBudgetSettings(GitHubBudgetProperties properties) {
    return properties.toSettings();
  }

  @Bean
  CollectorSearchSettings collectorSearchSettings(CollectorSearchProperties properties) {
    return properties.toSettings();
  }

  @Configuration(proxyBeanMethods = false)
  @EnableScheduling
  @org.springframework.boot.autoconfigure.condition.ConditionalOnExpression(
      "${rgm.orchestration.enabled:false} && ${spring.task.scheduling.enabled:true}")
  static class DispatchScheduling {}
}

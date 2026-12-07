package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.integration.github.AssignedGithubClient;
import com.kholodilin.collector.service.ObservationCheckpoint;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Same-package wiring for {@link AssignedTaskCollectionService} so its constructor can stay
 * package-private (avoids public EI_EXPOSE_REP2 on the GitHub client dependency). Conditions match
 * {@code CollectorExecutionConfiguration}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public class AssignedCollectionConfiguration {
  @Bean
  AssignedTaskCollectionService assignedTaskCollectionService(
      ObservationCheckpoint checkpoint, AssignedGithubClient github) {
    return new AssignedTaskCollectionService(checkpoint, github);
  }
}

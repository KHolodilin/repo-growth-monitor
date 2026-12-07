package com.kholodilin.collector.configuration;

import com.kholodilin.collector.integration.github.AssignedGithubClient;
import com.kholodilin.collector.service.ObservationCheckpoint;
import com.kholodilin.collector.service.collection.AssignedTaskCollectionService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires {@link AssignedTaskCollectionService} under {@code configuration..} (ArchUnit). Uses {@link
 * AssignedTaskCollectionService#create} so the service keeps a private constructor and avoids
 * public EI_EXPOSE_REP2 on the GitHub client dependency. Conditions match {@link
 * CollectorExecutionConfiguration}.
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
    return AssignedTaskCollectionService.create(checkpoint, github);
  }
}

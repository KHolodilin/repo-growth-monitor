package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.integration.CollectorNodeClient;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.collection.repository.CollectorNodeMonitorJdbcRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(
    name = {
      "rgm.orchestration.enabled",
      "rgm.credentials.enabled",
      "rgm.orchestration.recovery.enabled"
    },
    havingValue = "true")
public class CollectorMonitorDependencies {
  private final CollectorNodeMonitorJdbcRepository nodesDb;
  private final OrchestrationSettings nodes;
  private final RecoverySettings policy;
  private final CollectorNodeClient client;

  public CollectorMonitorDependencies(
      CollectorNodeMonitorJdbcRepository nodesDb,
      OrchestrationSettings nodes,
      RecoverySettings policy,
      CollectorNodeClient client) {
    this.nodesDb = nodesDb;
    this.nodes = nodes;
    this.policy = policy;
    this.client = client;
  }

  public CollectorNodeMonitorJdbcRepository nodesDb() {
    return nodesDb;
  }

  public OrchestrationSettings nodes() {
    return nodes;
  }

  public RecoverySettings policy() {
    return policy;
  }

  public CollectorNodeClient client() {
    return client;
  }
}

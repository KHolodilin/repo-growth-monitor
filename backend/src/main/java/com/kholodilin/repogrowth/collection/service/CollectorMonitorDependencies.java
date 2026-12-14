package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.integration.CollectorNodeTransport;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.collection.repository.CollectorNodeMonitorJdbcRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@RequiredArgsConstructor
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
  private final CollectorNodeTransport client;

  public CollectorNodeMonitorJdbcRepository nodesDb() {
    return nodesDb;
  }

  public OrchestrationSettings nodes() {
    return nodes;
  }

  public RecoverySettings policy() {
    return policy;
  }

  public CollectorNodeTransport client() {
    return client;
  }
}

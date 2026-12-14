package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.collection.repository.CollectorNodeMonitorJdbcRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Eligibility based on stored node health. When recovery probing is disabled, nodes are not gated
 * by health rows and are treated as eligible for dispatch.
 */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(
    name = {
      "rgm.orchestration.enabled",
      "rgm.credentials.enabled",
      "rgm.orchestration.recovery.enabled"
    },
    havingValue = "true")
public class CollectorNodeEligibilityService implements CollectorNodeEligibility {
  private final CollectorNodeMonitorJdbcRepository nodesDb;
  private final RecoverySettings recovery;

  @Override
  public boolean eligible(String nodeKey) {
    return nodesDb.isEligible(nodeKey, recovery.nodeInterval().multipliedBy(3).toMillis());
  }
}

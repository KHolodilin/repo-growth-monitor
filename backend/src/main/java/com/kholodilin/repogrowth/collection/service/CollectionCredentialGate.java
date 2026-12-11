package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class CollectionCredentialGate {
  private final ObjectProvider<CredentialVault> credentialVault;
  private final ObjectProvider<CollectorNodeEligibility> nodeEligibility;

  public boolean vaultAvailable() {
    return credentialVault.getIfAvailable() != null;
  }

  public AuthorizationScope scope(long repositoryId) {
    CredentialVault vault = credentialVault.getIfAvailable();
    return vault == null ? null : vault.scope(repositoryId);
  }

  public AuthorizationScope discoveryScope(String credentialRef) {
    CredentialVault vault = credentialVault.getIfAvailable();
    if (vault == null) {
      throw CollectionRequestCreation.discoveryCredentialRequired();
    }
    return vault.discoveryScope(credentialRef);
  }

  public boolean nodeEligible(String nodeKey) {
    CollectorNodeEligibility eligibility = nodeEligibility.getIfAvailable();
    return eligibility == null || eligibility.eligible(nodeKey);
  }
}

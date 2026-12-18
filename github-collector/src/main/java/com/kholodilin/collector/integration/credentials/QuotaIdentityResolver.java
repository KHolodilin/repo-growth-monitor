package com.kholodilin.collector.integration.credentials;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;

/**
 * Resolves an unknown credential into a chargeable GitHub quota bucket. Implemented by the GitHub
 * integration; credentials only depends on this contract.
 */
@FunctionalInterface
public interface QuotaIdentityResolver {
  String ensure(
      String origin, JobRequest job, String credentialRef, String credentialVersion, String token);
}

package com.kholodilin.collector.model;

import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import java.time.Instant;

/** Cached credential lease with local expiry. */
public record CredentialSecret(CredentialLease lease, Instant until) {
  @Override
  public String toString() {
    return "CredentialSecret[REDACTED]";
  }
}

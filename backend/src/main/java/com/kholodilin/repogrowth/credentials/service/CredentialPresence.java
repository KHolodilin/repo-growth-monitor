package com.kholodilin.repogrowth.credentials.service;

import com.kholodilin.repogrowth.credentials.repository.CredentialJdbcRepository;
import org.springframework.stereotype.Service;

/**
 * Whether any non-revoked vault credential exists. Unlike {@link CredentialVault} this is wired
 * even when the vault is disabled, so status reporting never depends on vault configuration.
 */
@Service
public class CredentialPresence {
  private final CredentialJdbcRepository credentials;

  public CredentialPresence(CredentialJdbcRepository credentials) {
    this.credentials = credentials;
  }

  public boolean hasActiveCredential() {
    return credentials.hasActiveCredential();
  }
}

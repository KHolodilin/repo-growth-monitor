package com.kholodilin.repogrowth.credentials.model;

import java.time.Duration;
import java.util.Map;

/** Plain validated credential vault settings (no Spring binding types). */
public record CredentialVaultSettings(
    boolean enabled, String activeKeyId, Map<String, String> encryptionKeys, Duration cacheLease) {
  public CredentialVaultSettings {
    encryptionKeys = encryptionKeys == null ? Map.of() : Map.copyOf(encryptionKeys);
  }

  @Override
  public String toString() {
    return "CredentialVaultSettings[encryptionKeys=REDACTED]";
  }
}

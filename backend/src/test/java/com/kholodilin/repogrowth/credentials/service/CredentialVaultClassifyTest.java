package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** U10 — vault never leaves credentials on github:unclassified. */
class CredentialVaultClassifyTest {

  @Test
  void unknownOwnerOldRowsAndRotationDoNotMintACredentialQuota() {
    assertThat(CredentialVaultService.classifyQuotaIdentity("pat-a", null))
        .isEqualTo("github:unclassified");
    assertThat(CredentialVaultService.classifyQuotaIdentity("pat-b", "github:unclassified"))
        .isEqualTo("github:unclassified");
    assertThat(
            CredentialVaultService.classifyQuotaIdentity("pat-rotated", "github:credential:pat-a"))
        .isEqualTo("github:unclassified");
    assertThat(CredentialVaultService.classifyQuotaIdentity("pat-a", "github:user:7"))
        .isEqualTo("github:user:7");
    assertThat(CredentialVaultService.classifyQuotaIdentity("pat-b", "github:user:7"))
        .isEqualTo("github:user:7");
  }

  @Test
  void classifiedIdentitiesArePreserved() {
    assertThat(CredentialVaultService.classifyQuotaIdentity("github-main", "github:user:101"))
        .isEqualTo("github:user:101");
    assertThat(CredentialVaultService.classifyQuotaIdentity("x", "quota-a")).isEqualTo("quota-a");
  }
}

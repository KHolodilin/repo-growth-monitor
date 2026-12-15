package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** U10 — vault never leaves credentials on github:unclassified. */
class CredentialVaultClassifyTest {

  @Test
  void unclassifiedBecomesCredentialScoped() {
    assertThat(CredentialVaultService.classifyQuotaIdentity("github-main", null))
        .isEqualTo("github:credential:github-main");
    assertThat(CredentialVaultService.classifyQuotaIdentity("github-main", "github:unclassified"))
        .isEqualTo("github:credential:github-main");
  }

  @Test
  void classifiedIdentitiesArePreserved() {
    assertThat(CredentialVaultService.classifyQuotaIdentity("github-main", "github:user:101"))
        .isEqualTo("github:user:101");
    assertThat(CredentialVaultService.classifyQuotaIdentity("x", "quota-a")).isEqualTo("quota-a");
  }
}

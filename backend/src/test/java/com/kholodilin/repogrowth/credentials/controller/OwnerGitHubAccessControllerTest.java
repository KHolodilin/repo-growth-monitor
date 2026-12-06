package com.kholodilin.repogrowth.credentials.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.credentials.controller.OwnerGitHubAccessController.AddTokenRequest;
import com.kholodilin.repogrowth.credentials.controller.OwnerGitHubAccessController.ReplaceTokenRequest;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class OwnerGitHubAccessControllerTest {

  @Test
  void tokenRequestToStringNeverLeaksSecrets() {
    AddTokenRequest add =
        new AddTokenRequest(
            "primary", "desc", "ghp_super_secret_token", Instant.parse("2027-01-01T00:00:00Z"));
    ReplaceTokenRequest replace =
        new ReplaceTokenRequest(
            "ghp_replacement_secret", Instant.parse("2027-02-01T00:00:00Z"), 3L);

    assertThat(add.toString()).isEqualTo("AddTokenRequest[REDACTED]");
    assertThat(replace.toString()).isEqualTo("ReplaceTokenRequest[REDACTED]");
    assertThat(add.toString()).doesNotContain("ghp_");
    assertThat(replace.toString()).doesNotContain("ghp_");
  }
}

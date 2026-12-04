package com.kholodilin.repogrowth.collection.integration.github;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * Guards the collector-only cutover: the product backend must not ship a GitHub product client or
 * GitHub wire DTO re-parsers. Typed collector-contracts are the only observation ingress.
 */
class NoProductGitHubClientPresentTest {

  @Test
  void legacyProductGitHubClientClassIsAbsent() {
    assertThatThrownBy(() ->
            Class.forName(
                "com.kholodilin.repogrowth.collection.integration.github.client.GitHubClient"))
        .isInstanceOf(ClassNotFoundException.class);
  }

  @Test
  void legacyProductGitHubPropertiesClassIsAbsent() {
    assertThatThrownBy(
            () -> Class.forName("com.kholodilin.repogrowth.common.config.GitHubProperties"))
        .isInstanceOf(ClassNotFoundException.class);
  }

  @Test
  void legacyProductGitHubClientConfigClassIsAbsent() {
    assertThatThrownBy(() ->
            Class.forName(
                "com.kholodilin.repogrowth.collection.integration.github.configuration.GitHubClientConfig"))
        .isInstanceOf(ClassNotFoundException.class);
  }

  @Test
  void githubSnapshotMapperIsAbsent() {
    assertThatThrownBy(() ->
            Class.forName(
                "com.kholodilin.repogrowth.collection.integration.github.GitHubSnapshotMapper"))
        .isInstanceOf(ClassNotFoundException.class);
  }

  @Test
  void githubRepositoryResponseWireDtoIsAbsent() {
    assertThatThrownBy(() ->
            Class.forName(
                "com.kholodilin.repogrowth.collection.integration.github.GitHubRepositoryResponse"))
        .isInstanceOf(ClassNotFoundException.class);
  }
}

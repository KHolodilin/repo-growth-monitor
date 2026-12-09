package com.kholodilin.collector.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class GitHubRequestFailureExceptionTest {
  @Test
  void mapsUnauthorizedWithoutRetryToAuthenticationFailed() {
    assertThat(new GitHubRequestFailureException(401).toSemantic())
        .isInstanceOf(GitHubAuthenticationFailedException.class);
  }

  @Test
  void mapsForbiddenWithRetryToRateLimited() {
    Instant retryAt = Instant.parse("2030-01-01T00:00:00Z");
    assertThat(new GitHubRequestFailureException(403, retryAt).toSemantic())
        .isInstanceOf(GitHubRateLimitedException.class)
        .extracting(error -> ((GitHubRateLimitedException) error).retryAt())
        .isEqualTo(retryAt);
  }
}

package com.kholodilin.collector.model;

import java.time.Instant;

/**
 * Transport-level GitHub request failure. Mapped to a semantic {@link GitHubSourceException} before
 * leaving the integration layer.
 */
public final class GitHubRequestFailureException extends RuntimeException {
  private final int status;
  private final Instant retryAt;

  public GitHubRequestFailureException(int status) {
    this(status, null);
  }

  public GitHubRequestFailureException(int status, Instant retryAt) {
    super("GitHub request failed (HTTP " + status + ")");
    this.status = status;
    this.retryAt = retryAt;
  }

  public Instant retryAt() {
    return retryAt;
  }

  public int status() {
    return status;
  }

  /**
   * Maps the transport-level outcome to the semantic error the service layer decides on. HTTP
   * status codes never leave the integration layer as raw numbers after this mapping.
   */
  public GitHubSourceException toSemantic() {
    if (status == 429) {
      return new GitHubRateLimitedException(
          retryAt != null ? retryAt : Instant.now().plusSeconds(60));
    }
    if (status == 403 && retryAt != null) {
      return new GitHubRateLimitedException(retryAt);
    }
    return switch (status) {
      case 413 -> new GitHubResponseTooLargeException();
      case 401 -> new GitHubAuthenticationFailedException();
      case 404 -> new GitHubNotFoundException();
      case 403 -> new GitHubPermissionDeniedException();
      default -> new GitHubSourceUnavailableException();
    };
  }
}

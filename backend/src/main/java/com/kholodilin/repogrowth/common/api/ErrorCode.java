package com.kholodilin.repogrowth.common.api;

public enum ErrorCode {
  VALIDATION_ERROR("Invalid request"),
  IDEMPOTENCY_CONFLICT("Idempotency key was used for different content"),
  CONFLICT("Conflict"),
  NOT_FOUND("Not found"),
  UNAUTHORIZED("Authentication required"),
  FORBIDDEN("ADMIN role required"),
  GITHUB_AUTH_ERROR("GitHub authentication failed"),
  GITHUB_RATE_LIMIT_EXCEEDED("GitHub rate limit exceeded"),
  GITHUB_API_ERROR("GitHub API error"),
  DATABASE_ERROR("Data temporarily unavailable"),
  INTERNAL_ERROR("Internal server error");

  private final String fallbackMessage;

  ErrorCode(String fallbackMessage) {
    this.fallbackMessage = fallbackMessage;
  }

  public String fallbackMessage() {
    return fallbackMessage;
  }
}

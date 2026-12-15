package com.kholodilin.collector.model;

/** Sanitized boundary exception: never attach a response body or credential-bearing cause. */
public final class CredentialUnavailableException extends RuntimeException {
  public static final String CODE = "CREDENTIAL_UNAVAILABLE";

  private final String detailCode;

  public CredentialUnavailableException() {
    this(CODE);
  }

  public CredentialUnavailableException(String detailCode) {
    super("GitHub credential is unavailable");
    this.detailCode = detailCode == null || detailCode.isBlank() ? CODE : detailCode;
  }

  public String code() {
    return detailCode;
  }
}

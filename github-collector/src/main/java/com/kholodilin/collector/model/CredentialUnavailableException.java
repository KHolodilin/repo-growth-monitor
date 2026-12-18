package com.kholodilin.collector.model;

/** Sanitized boundary exception: never attach a response body or credential-bearing cause. */
public final class CredentialUnavailableException extends RuntimeException {
  public static final String CODE = "CREDENTIAL_UNAVAILABLE";
  public static final String BUDGET_DENIED = "BUDGET_DENIED";

  private final String detailCode;

  public CredentialUnavailableException() {
    this(CODE);
  }

  public CredentialUnavailableException(String detailCode) {
    super(messageFor(detailCode));
    this.detailCode = detailCode == null || detailCode.isBlank() ? CODE : detailCode;
  }

  public String code() {
    return detailCode;
  }

  private static String messageFor(String detailCode) {
    if (BUDGET_DENIED.equals(detailCode)) {
      return "GitHub shared budget denied the request";
    }
    return "GitHub credential is unavailable";
  }
}

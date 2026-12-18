package com.kholodilin.collector.model;

import com.kholodilin.collector.util.QuotaIdentityPolicy;

/**
 * Lease resolved a token, but {@link QuotaIdentityPolicy#UNCLASSIFIED} cannot charge an ordinary
 * job until classification completes. Soft-defer, not a missing credential.
 */
public final class QuotaIdentityUnclassifiedException extends RuntimeException {
  public static final String CODE = "QUOTA_IDENTITY_UNCLASSIFIED";

  private final String credentialRef;
  private final String jobType;

  public QuotaIdentityUnclassifiedException(String credentialRef, String jobType) {
    super(
        "Token present for credentialRef="
            + credentialRef
            + " but quota identity is "
            + QuotaIdentityPolicy.UNCLASSIFIED
            + "; jobType="
            + jobType
            + " cannot charge it until classified");
    this.credentialRef = credentialRef;
    this.jobType = jobType;
  }

  public String code() {
    return CODE;
  }

  public String credentialRef() {
    return credentialRef;
  }

  public String jobType() {
    return jobType;
  }
}

package com.kholodilin.repogrowth.collection.model;

import java.time.Duration;
import java.util.List;

/** Plain, already validated shared GitHub budget settings. */
public record GitHubBudgetSettings(
    long coreHourly,
    long searchPerMinute,
    long coreReserve,
    long searchReserve,
    Duration permitLease,
    List<String> allowedPublicIdentities) {
  public GitHubBudgetSettings {
    allowedPublicIdentities =
        allowedPublicIdentities == null ? List.of() : List.copyOf(allowedPublicIdentities);
  }

  /** Backward-compatible constructor without public-identity allowlist. */
  public GitHubBudgetSettings(
      long coreHourly,
      long searchPerMinute,
      long coreReserve,
      long searchReserve,
      Duration permitLease) {
    this(coreHourly, searchPerMinute, coreReserve, searchReserve, permitLease, List.of());
  }

  public boolean allowsPublicIdentity(String identity) {
    return identity != null && allowedPublicIdentities.contains(identity);
  }
}

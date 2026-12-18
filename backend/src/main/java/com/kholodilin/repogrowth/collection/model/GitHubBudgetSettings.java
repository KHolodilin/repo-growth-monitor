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
    List<String> allowedPublicIdentities,
    long graphqlHourly,
    long anonymousHourly,
    long graphqlPointCost) {
  public GitHubBudgetSettings {
    allowedPublicIdentities =
        allowedPublicIdentities == null ? List.of() : List.copyOf(allowedPublicIdentities);
    if (graphqlHourly <= 0) {
      graphqlHourly = 5_000;
    }
    if (anonymousHourly <= 0) {
      anonymousHourly = 60;
    }
    if (graphqlPointCost <= 0) {
      graphqlPointCost = 1;
    }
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

  /** Backward-compatible constructor with the public-identity allowlist and default costs. */
  public GitHubBudgetSettings(
      long coreHourly,
      long searchPerMinute,
      long coreReserve,
      long searchReserve,
      Duration permitLease,
      List<String> allowedPublicIdentities) {
    this(
        coreHourly,
        searchPerMinute,
        coreReserve,
        searchReserve,
        permitLease,
        allowedPublicIdentities,
        5_000,
        60,
        1);
  }

  public boolean allowsPublicIdentity(String identity) {
    return identity != null && allowedPublicIdentities.contains(identity);
  }
}

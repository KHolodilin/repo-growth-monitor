package com.kholodilin.collector.model;

import java.time.Duration;
import java.util.List;

/** Process-local GitHub budget ceilings and reserves for this collector node. */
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

  public boolean allowsPublicIdentity(String identity) {
    return identity != null && allowedPublicIdentities.contains(identity);
  }
}

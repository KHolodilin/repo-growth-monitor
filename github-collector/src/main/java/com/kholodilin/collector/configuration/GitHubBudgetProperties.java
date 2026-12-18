package com.kholodilin.collector.configuration;

import com.kholodilin.collector.model.GitHubBudgetSettings;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Collector-owned GitHub budget ceilings ({@code collector.github-budget.*}). */
@ConfigurationProperties("collector.github-budget")
public record GitHubBudgetProperties(
    long coreHourly,
    long searchPerMinute,
    long coreReserve,
    long searchReserve,
    Duration permitLease,
    List<String> allowedPublicIdentities,
    long graphqlHourly,
    long anonymousHourly,
    long graphqlPointCost) {
  public GitHubBudgetProperties {
    coreHourly = coreHourly == 0 ? 3000 : coreHourly;
    searchPerMinute = searchPerMinute == 0 ? 20 : searchPerMinute;
    coreReserve = coreReserve == 0 ? 10 : coreReserve;
    searchReserve = searchReserve == 0 ? 1 : searchReserve;
    permitLease = permitLease == null ? Duration.ofSeconds(60) : permitLease;
    allowedPublicIdentities =
        allowedPublicIdentities == null ? List.of() : List.copyOf(allowedPublicIdentities);
    graphqlHourly = graphqlHourly == 0 ? 5000 : graphqlHourly;
    anonymousHourly = anonymousHourly == 0 ? 60 : anonymousHourly;
    graphqlPointCost = graphqlPointCost == 0 ? 1 : graphqlPointCost;
    if (coreHourly <= coreReserve
        || searchPerMinute <= searchReserve
        || coreReserve < 0
        || searchReserve < 0
        || graphqlHourly < 1
        || anonymousHourly < 1
        || graphqlPointCost < 1
        || permitLease.compareTo(Duration.ofSeconds(15)) < 0
        || permitLease.compareTo(Duration.ofMinutes(2)) > 0) {
      throw new IllegalArgumentException("Invalid GitHub budget policy");
    }
  }

  public GitHubBudgetSettings toSettings() {
    return new GitHubBudgetSettings(
        coreHourly,
        searchPerMinute,
        coreReserve,
        searchReserve,
        permitLease,
        allowedPublicIdentities,
        graphqlHourly,
        anonymousHourly,
        graphqlPointCost);
  }
}

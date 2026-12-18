package com.kholodilin.collector.configuration;

import com.kholodilin.collector.model.PacingSettings;
import com.kholodilin.collector.model.RetrySettings;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Local GitHub pacing and technical retry for this collector node. Quota buckets are owned by the
 * collector ({@code collector.github-budget.*}).
 */
@ConfigurationProperties("collector.github")
public record GitHubClientProperties(Pacing pacing, Retry retry) {
  public GitHubClientProperties {
    pacing =
        pacing == null
            ? new Pacing(
                1,
                Duration.ofMillis(1200),
                Duration.ofMillis(3000),
                Duration.ofMillis(1200),
                10_000L,
                Duration.ofHours(1))
            : pacing;
    retry =
        retry == null
            ? new Retry(5, Duration.ofSeconds(5), Duration.ofMinutes(5), 2.0, 0.2)
            : retry;
  }

  public PacingSettings pacingSettings() {
    return new PacingSettings(
        pacing.concurrency(),
        pacing.coreInterval(),
        pacing.searchInterval(),
        pacing.graphqlInterval(),
        pacing.bucketCacheMaximumSize(),
        pacing.bucketCacheExpireAfterAccess());
  }

  public RetrySettings retrySettings() {
    return new RetrySettings(
        retry.maxAttempts(),
        retry.initialDelay(),
        retry.maxDelay(),
        retry.multiplier(),
        retry.jitter());
  }

  /** Bucket4j concurrency, per-resource intervals, and bucket-cache sizing on this VPS. */
  public record Pacing(
      Integer concurrency,
      Duration coreInterval,
      Duration searchInterval,
      Duration graphqlInterval,
      Long bucketCacheMaximumSize,
      Duration bucketCacheExpireAfterAccess) {
    public Pacing {
      int resolvedConcurrency = concurrency == null ? 1 : concurrency.intValue();
      Duration resolvedCore = coreInterval == null ? Duration.ofMillis(1200) : coreInterval;
      Duration resolvedSearch = searchInterval == null ? Duration.ofMillis(3000) : searchInterval;
      Duration resolvedGraphql =
          graphqlInterval == null ? Duration.ofMillis(1200) : graphqlInterval;
      long resolvedCacheSize =
          bucketCacheMaximumSize == null ? 10_000L : bucketCacheMaximumSize.longValue();
      Duration resolvedExpire =
          bucketCacheExpireAfterAccess == null ? Duration.ofHours(1) : bucketCacheExpireAfterAccess;
      if (resolvedConcurrency < 1
          || resolvedConcurrency > 32
          || resolvedCore.toMillis() < 1
          || resolvedSearch.toMillis() < 1
          || resolvedGraphql.toMillis() < 1
          || resolvedCacheSize < 1
          || resolvedExpire.isZero()
          || resolvedExpire.isNegative())
        throw new IllegalArgumentException("Invalid GitHub pacing");
      concurrency = resolvedConcurrency;
      coreInterval = resolvedCore;
      searchInterval = resolvedSearch;
      graphqlInterval = resolvedGraphql;
      bucketCacheMaximumSize = resolvedCacheSize;
      bucketCacheExpireAfterAccess = resolvedExpire;
    }

    public Duration interval(String resource) {
      return switch (resource) {
        case "search" -> searchInterval;
        case "graphql" -> graphqlInterval;
        default -> coreInterval;
      };
    }
  }

  /**
   * Technical GitHub retries; quota/429 waits do not consume attempts. Boxed numeric fields keep
   * absent settings distinct from an explicit {@code 0} (jitter off).
   */
  public record Retry(
      Integer maxAttempts,
      Duration initialDelay,
      Duration maxDelay,
      Double multiplier,
      Double jitter) {
    public Retry {
      int resolvedAttempts = maxAttempts == null ? 5 : maxAttempts.intValue();
      Duration resolvedInitial = initialDelay == null ? Duration.ofSeconds(5) : initialDelay;
      Duration resolvedMax = maxDelay == null ? Duration.ofMinutes(5) : maxDelay;
      double resolvedMultiplier = multiplier == null ? 2.0 : multiplier.doubleValue();
      double resolvedJitter = jitter == null ? 0.2 : jitter.doubleValue();
      if (resolvedAttempts < 1
          || resolvedAttempts > 20
          || resolvedInitial.toMillis() < 1
          || resolvedMax.compareTo(resolvedInitial) < 0
          || resolvedMultiplier < 1
          || resolvedJitter < 0
          || resolvedJitter > 1) throw new IllegalArgumentException("Invalid GitHub retry policy");
      maxAttempts = resolvedAttempts;
      initialDelay = resolvedInitial;
      maxDelay = resolvedMax;
      multiplier = resolvedMultiplier;
      jitter = resolvedJitter;
    }
  }
}

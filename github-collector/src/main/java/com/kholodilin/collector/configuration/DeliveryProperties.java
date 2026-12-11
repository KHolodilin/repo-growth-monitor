package com.kholodilin.collector.configuration;

import com.kholodilin.collector.model.DeliverySettings;
import com.kholodilin.collector.model.RetrySettings;
import java.net.URI;
import java.time.Duration;
import java.util.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;

@ConfigurationProperties("collector.delivery")
public record DeliveryProperties(
    boolean enabled,
    Duration lease,
    Duration retryDelay,
    Duration pollInterval,
    int maximumAttempts,
    boolean allowHttp,
    List<Destination> destinations,
    @NestedConfigurationProperty Retry retry) {
  public DeliveryProperties {
    lease = lease == null ? Duration.ofSeconds(60) : lease;
    retryDelay = retryDelay == null ? Duration.ofSeconds(5) : retryDelay;
    pollInterval = pollInterval == null ? Duration.ofMillis(500) : pollInterval;
    maximumAttempts = maximumAttempts == 0 ? 12 : maximumAttempts;
    destinations = destinations == null ? List.of() : List.copyOf(destinations);
    retry =
        retry == null
            ? new Retry(maximumAttempts, retryDelay, Duration.ofMinutes(5), 2.0d, 0.2d)
            : retry;
    if (lease.compareTo(Duration.ofSeconds(30)) < 0
        || lease.compareTo(Duration.ofMinutes(10)) > 0
        || retryDelay.toMillis() < 1
        || pollInterval.toMillis() < 1
        || maximumAttempts < 1
        || maximumAttempts > 100)
      throw new IllegalArgumentException("Invalid result delivery policy");
    Set<String> names = new HashSet<>();
    for (var destination : destinations) {
      var uri = destination.endpoint();
      if (destination.ref() == null
          || destination.origin() == null
          || !names.add(destination.origin() + ":" + destination.ref())
          || uri == null
          || uri.getHost() == null
          || uri.getUserInfo() != null
          || uri.getQuery() != null
          || uri.getFragment() != null
          || !("https".equals(uri.getScheme()) || (allowHttp && "http".equals(uri.getScheme()))))
        throw new IllegalArgumentException("Trusted unique result destinations are required");
    }
    if (enabled && destinations.isEmpty())
      throw new IllegalArgumentException("Result delivery destination is required");
  }

  public DeliverySettings toSettings() {
    return new DeliverySettings(
        lease,
        pollInterval,
        new RetrySettings(
            retry.maxAttempts(),
            retry.initialDelay(),
            retry.maxDelay(),
            retry.multiplier(),
            retry.jitter()),
        destinations.stream()
            .map(d -> new DeliverySettings.Destination(d.ref(), d.origin(), d.endpoint()))
            .toList());
  }

  /**
   * Delivery retries. Boxed numeric fields keep absent settings distinct from an explicit {@code 0}
   * (jitter off).
   */
  public record Retry(
      Integer maxAttempts,
      Duration initialDelay,
      Duration maxDelay,
      Double multiplier,
      Double jitter) {
    public Retry {
      int resolvedAttempts = maxAttempts == null ? 12 : maxAttempts.intValue();
      Duration resolvedInitial = initialDelay == null ? Duration.ofSeconds(5) : initialDelay;
      Duration resolvedMax = maxDelay == null ? Duration.ofMinutes(5) : maxDelay;
      double resolvedMultiplier = multiplier == null ? 2.0 : multiplier.doubleValue();
      double resolvedJitter = jitter == null ? 0.2 : jitter.doubleValue();
      if (resolvedAttempts < 1
          || resolvedAttempts > 100
          || resolvedInitial.toMillis() < 1
          || resolvedMax.compareTo(resolvedInitial) < 0
          || resolvedMultiplier < 1
          || resolvedJitter < 0
          || resolvedJitter > 1)
        throw new IllegalArgumentException("Invalid delivery retry policy");
      maxAttempts = resolvedAttempts;
      initialDelay = resolvedInitial;
      maxDelay = resolvedMax;
      multiplier = resolvedMultiplier;
      jitter = resolvedJitter;
    }
  }

  public record Destination(String ref, String origin, URI endpoint) {}
}

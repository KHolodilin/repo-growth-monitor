package com.kholodilin.collector.configuration;

import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.PublicAccessSettings;
import com.kholodilin.collector.model.WorkerPoolSettings;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("collector.execution")
public record ExecutionProperties(
    boolean enabled,
    URI apiBaseUrl,
    boolean allowHttp,
    Duration lease,
    Duration pollInterval,
    Duration requestTimeout,
    int maximumFailures,
    int maximumPages,
    int maximumPayloadBytes,
    Workers workers,
    PublicSources publicSources) {
  public record Workers(
      Integer metrics, Integer traffic, Integer search, Integer heavy, Integer service) {}

  public record PublicSources(
      boolean enabled,
      String botToken,
      String botQuotaIdentity,
      boolean anonymousEnabled,
      String anonymousEgressGroup) {}

  public ExecutionProperties {
    apiBaseUrl = apiBaseUrl == null ? URI.create("https://api.github.com") : apiBaseUrl;
    lease = lease == null ? Duration.ofMinutes(1) : lease;
    pollInterval = pollInterval == null ? Duration.ofMillis(250) : pollInterval;
    requestTimeout = requestTimeout == null ? Duration.ofSeconds(10) : requestTimeout;
    maximumFailures = maximumFailures == 0 ? 5 : maximumFailures;
    maximumPages = maximumPages == 0 ? 5 : maximumPages;
    maximumPayloadBytes = maximumPayloadBytes == 0 ? 5 * 1024 * 1024 : maximumPayloadBytes;
    workers = workers == null ? new Workers(null, null, null, null, null) : workers;
    publicSources =
        publicSources == null
            ? new PublicSources(false, null, null, false, "default")
            : publicSources;
    if (apiBaseUrl.getHost() == null
        || apiBaseUrl.getUserInfo() != null
        || apiBaseUrl.getQuery() != null
        || apiBaseUrl.getFragment() != null
        || !("https".equals(apiBaseUrl.getScheme())
            || (allowHttp && "http".equals(apiBaseUrl.getScheme()))))
      throw new IllegalArgumentException("Trusted GitHub API base is required");
    if (requestTimeout.toMillis() < 1
        || requestTimeout.compareTo(Duration.ofSeconds(15)) > 0
        || lease.compareTo(requestTimeout.multipliedBy(3)) < 0
        || lease.compareTo(Duration.ofHours(1)) > 0
        || pollInterval.toMillis() < 1
        || maximumFailures < 1
        || maximumFailures > 20
        || maximumPages < 1
        || maximumPages > 100
        || maximumPayloadBytes < 1024
        || maximumPayloadBytes > 5 * 1024 * 1024)
      throw new IllegalArgumentException("Invalid Collector execution policy");
  }

  public ExecutionSettings toSettings() {
    WorkerPoolSettings defaults = WorkerPoolSettings.defaults();
    WorkerPoolSettings pools =
        new WorkerPoolSettings(
            workers.metrics() == null ? defaults.metrics() : workers.metrics(),
            workers.traffic() == null ? defaults.traffic() : workers.traffic(),
            workers.search() == null ? defaults.search() : workers.search(),
            workers.heavy() == null ? defaults.heavy() : workers.heavy(),
            workers.service() == null ? defaults.service() : workers.service());
    PublicAccessSettings publicAccess =
        new PublicAccessSettings(
            publicSources.enabled(),
            publicSources.botToken(),
            publicSources.botQuotaIdentity(),
            publicSources.anonymousEnabled(),
            publicSources.anonymousEgressGroup());
    return new ExecutionSettings(
        apiBaseUrl,
        lease,
        pollInterval,
        requestTimeout,
        maximumFailures,
        maximumPages,
        maximumPayloadBytes,
        pools,
        publicAccess);
  }
}

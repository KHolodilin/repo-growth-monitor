package com.kholodilin.collector.configuration;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.integration.credentials.QuotaBucketRegistry;
import com.kholodilin.collector.integration.github.AssignedGithubClient;
import com.kholodilin.collector.integration.github.BackendPublicSearchShare;
import com.kholodilin.collector.integration.github.ConditionalGetCache;
import com.kholodilin.collector.integration.github.ConditionalGetExchange;
import com.kholodilin.collector.integration.github.ContentObservationMapping;
import com.kholodilin.collector.integration.github.GitHubBudgetClient;
import com.kholodilin.collector.integration.github.GitHubJsonProjector;
import com.kholodilin.collector.integration.github.GitHubObservationMapper;
import com.kholodilin.collector.integration.github.GitHubPermitAcquirer;
import com.kholodilin.collector.integration.github.GitHubRateLimitObserver;
import com.kholodilin.collector.integration.github.GitHubRequestLimiter;
import com.kholodilin.collector.integration.github.GitHubResponseExchange;
import com.kholodilin.collector.integration.github.GitHubSourceReader;
import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchClient;
import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchCoordinator;
import com.kholodilin.collector.integration.github.IssuePullObservationMapping;
import com.kholodilin.collector.integration.github.LocalGitHubPacer;
import com.kholodilin.collector.integration.github.QuotaIdentityClassifier;
import com.kholodilin.collector.integration.github.RepositoryObservationMapping;
import com.kholodilin.collector.integration.github.SharedGitHubBudget;
import com.kholodilin.collector.integration.github.TrafficSearchObservationMapping;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubBudgetSettings;
import com.kholodilin.collector.model.LocalGitHubPacerKey;
import com.kholodilin.collector.model.PacingSettings;
import com.kholodilin.collector.model.RetrySettings;
import com.kholodilin.collector.repository.InMemoryObservationStore;
import com.kholodilin.collector.service.JobExecutionService;
import com.kholodilin.collector.service.JobPollExecutor;
import com.kholodilin.collector.service.ObservationCheckpoint;
import com.kholodilin.collector.service.SharedObservationRegistry;
import io.github.bucket4j.Bucket;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
@EnableConfigurationProperties({
  ExecutionProperties.class,
  GitHubClientProperties.class,
  GitHubBudgetProperties.class
})
@ComponentScan(
    basePackageClasses = {
      GitHubSourceReader.class,
      CredentialedGitHubRequest.class,
      JobExecutionService.class,
      ObservationCheckpoint.class,
      InMemoryObservationStore.class
    },
    useDefaultFilters = false,
    includeFilters =
        @ComponentScan.Filter(
            type = FilterType.ASSIGNABLE_TYPE,
            classes = {
              LocalGitHubPacer.class,
              GitHubJsonProjector.class,
              RepositoryObservationMapping.class,
              IssuePullObservationMapping.class,
              ContentObservationMapping.class,
              TrafficSearchObservationMapping.class,
              GitHubObservationMapper.class,
              SharedGitHubBudget.class,
              GitHubBudgetClient.class,
              QuotaBucketRegistry.class,
              QuotaIdentityClassifier.class,
              GitHubRateLimitObserver.class,
              GitHubPermitAcquirer.class,
              GitHubRequestLimiter.class,
              GitHubResponseExchange.class,
              ConditionalGetCache.class,
              ConditionalGetExchange.class,
              CredentialedGitHubRequest.class,
              GitHubSourceReader.class,
              BackendPublicSearchShare.class,
              AssignedGithubClient.class,
              GraphQLRepositoryBatchClient.class,
              GraphQLRepositoryBatchCoordinator.class,
              InMemoryObservationStore.class,
              ObservationCheckpoint.class,
              JobPollExecutor.class,
              JobExecutionService.class
            }))
@Slf4j
public class CollectorExecutionConfiguration {
  @Bean
  ExecutionSettings executionSettings(ExecutionProperties properties) {
    return properties.toSettings();
  }

  @Bean
  GitHubBudgetSettings gitHubBudgetSettings(GitHubBudgetProperties properties) {
    return properties.toSettings();
  }

  @Bean
  PacingSettings pacingSettings(GitHubClientProperties github) {
    return github.pacingSettings();
  }

  public static final String LOCAL_GITHUB_PACER_BUCKETS = "localGitHubPacerBuckets";

  @Bean(name = LOCAL_GITHUB_PACER_BUCKETS)
  @ConditionalOnProperty(
      name = {
        "collector.execution.enabled",
        "collector.runtime.enabled",
        "collector.credentials.enabled"
      },
      havingValue = "true")
  Cache<LocalGitHubPacerKey, Bucket> localGitHubPacerBuckets(PacingSettings pacing) {
    return Caffeine.newBuilder()
        .maximumSize(pacing.bucketCacheMaximumSize())
        .expireAfterAccess(pacing.bucketCacheExpireAfterAccess())
        .build();
  }

  @Bean
  RetrySettings githubRetrySettings(GitHubClientProperties github) {
    return github.retrySettings();
  }

  /**
   * Process-local observation leases (TZ §7.1). Public search and topic pages also coalesce through
   * the backend page store, because this map is not visible to other collectors.
   */
  @Bean
  SharedObservationRegistry sharedObservationRegistry(Clock clock) {
    return new SharedObservationRegistry(clock, Duration.ofSeconds(30));
  }

  @Bean(name = JobExecutionService.HEARTBEAT_SCHEDULER, destroyMethod = "shutdownNow")
  ScheduledExecutorService collectorLeaseHeartbeats() {
    return Executors.newScheduledThreadPool(
        1,
        r -> {
          Thread t = new Thread(r, "collector-lease-heartbeat");
          t.setDaemon(true);
          return t;
        });
  }

  /**
   * Starts one poll loop per worker slot across METRICS/TRAFFIC/SEARCH/HEAVY/SERVICE so Search
   * backlog cannot monopolize core work (TZ §4 / A01).
   */
  @Bean
  SmartLifecycle collectorExecutionLoops(JobExecutionService executor, ExecutionSettings settings) {
    return new LaneWorkerLifecycle(executor, settings, log);
  }

  /** Test/helper alias for {@link #collectorExecutionLoops}. */
  SmartLifecycle collectorExecutionLoop(JobExecutionService executor, ExecutionSettings settings) {
    return collectorExecutionLoops(executor, settings);
  }
}

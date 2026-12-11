package com.kholodilin.collector.integration.github;

import com.github.benmanes.caffeine.cache.Cache;
import com.kholodilin.collector.configuration.CollectorExecutionConfiguration;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.LocalGitHubPacerKey;
import com.kholodilin.collector.model.PacingSettings;
import io.github.bucket4j.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Local protection supplements the durable RGM grant; it does not allocate shared quota. */
@Component
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class LocalGitHubPacer {
  private final Cache<LocalGitHubPacerKey, Bucket> buckets;
  private volatile Semaphore concurrent;
  private final PacingSettings pacing;

  public LocalGitHubPacer(
      @Qualifier(CollectorExecutionConfiguration.LOCAL_GITHUB_PACER_BUCKETS)
          Cache<LocalGitHubPacerKey, Bucket> buckets,
      PacingSettings pacing) {
    this.buckets = Objects.requireNonNull(buckets, "buckets");
    this.pacing = Objects.requireNonNull(pacing, "pacing");
  }

  private Semaphore concurrent() {
    Semaphore local = concurrent;
    if (local != null) {
      return local;
    }
    synchronized (this) {
      if (concurrent == null) {
        concurrent = new Semaphore(Objects.requireNonNull(pacing).concurrency(), true);
      }
      return concurrent;
    }
  }

  public Optional<CredentialedGitHubRequest.Permit> tryAcquire(String identity, String resource) {
    if (identity == null
        || identity.isBlank()
        || !Set.of("core", "search", "graphql").contains(resource))
      throw new IllegalArgumentException("Invalid pacing identity/resource");
    if (!concurrent().tryAcquire()) return Optional.empty();
    Duration interval = pacing.interval(resource);
    // Burst capacity matches node concurrency so parallel Collect does not stampede into
    // empty-bucket 429 defer loops (capacity 1 + many workers → recovery ATTEMPT_LIMIT).
    int burst = Math.max(1, pacing.concurrency());
    Bucket bucket =
        buckets.get(
            new LocalGitHubPacerKey(identity, resource),
            key ->
                Bucket.builder()
                    .addLimit(
                        Bandwidth.builder().capacity(burst).refillGreedy(burst, interval).build())
                    .build());
    if (!bucket.tryConsume(1)) {
      concurrent().release();
      return Optional.empty();
    }
    AtomicBoolean closed = new AtomicBoolean();
    return Optional.of(() -> {
      if (closed.compareAndSet(false, true)) concurrent().release();
    });
  }
}

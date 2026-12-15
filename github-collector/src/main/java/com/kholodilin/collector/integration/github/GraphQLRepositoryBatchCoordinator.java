package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchQuery.Target;
import com.kholodilin.collector.model.github.RepositoryObservation;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Accumulates compatible repository metric reads and flushes one GraphQL POST (TZ §7.2). Scope key
 * is origin + credential context; private scopes never mix clients.
 */
@Component
@Slf4j
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class GraphQLRepositoryBatchCoordinator implements DisposableBean {
  private final GraphQLRepositoryBatchClient batch;
  private final AssignedGithubClient rest;
  private final Duration window;
  private final boolean enabled;
  private final ScheduledExecutorService scheduler;
  private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

  @Autowired
  public GraphQLRepositoryBatchCoordinator(
      GraphQLRepositoryBatchClient batch, AssignedGithubClient rest) {
    this(batch, rest, Duration.ofMillis(50), true);
  }

  GraphQLRepositoryBatchCoordinator(
      GraphQLRepositoryBatchClient batch,
      AssignedGithubClient rest,
      Duration window,
      boolean enabled) {
    this.batch = Objects.requireNonNull(batch);
    this.rest = Objects.requireNonNull(rest);
    this.window = Objects.requireNonNull(window);
    this.enabled = enabled;
    ScheduledThreadPoolExecutor exec = new ScheduledThreadPoolExecutor(1);
    exec.setRemoveOnCancelPolicy(true);
    this.scheduler = exec;
  }

  public RepositoryObservation repository(String origin, JobRequest job) {
    Objects.requireNonNull(origin);
    Objects.requireNonNull(job);
    if (!enabled || job.repository() == null) {
      return rest.repository(origin, job);
    }
    String scope = scopeKey(origin, job);
    String alias =
        "r"
            + Integer.toHexString(
                Objects.hash(job.repository().owner(), job.repository().name(), job.jobId()));
    Target target = new Target(alias, job.repository().owner(), job.repository().name());
    CompletableFuture<RepositoryObservation> future = new CompletableFuture<>();
    Bucket bucket =
        buckets.computeIfAbsent(scope, key -> new Bucket(origin, job, new ArrayList<>()));
    synchronized (bucket) {
      bucket.pending.add(new Waiter(target, future));
      if (bucket.pending.size() >= GraphQLRepositoryBatchQuery.DEFAULT_MAX_TARGETS) {
        flushLocked(scope, bucket);
      } else if (bucket.scheduled.compareAndSet(false, true)) {
        scheduler.schedule(() -> flush(scope), window.toMillis(), TimeUnit.MILLISECONDS);
      }
    }
    try {
      return future.get(Math.max(window.toMillis() + 5_000L, 10_000L), TimeUnit.MILLISECONDS);
    } catch (Exception failure) {
      log.warn("GraphQL repository batch join failed; falling back to REST origin={}", origin);
      return rest.repository(origin, job);
    }
  }

  private void flush(String scope) {
    Bucket bucket = buckets.get(scope);
    if (bucket == null) {
      return;
    }
    synchronized (bucket) {
      flushLocked(scope, bucket);
    }
  }

  private void flushLocked(String scope, Bucket bucket) {
    List<Waiter> waiters = List.copyOf(bucket.pending);
    bucket.pending.clear();
    bucket.scheduled.set(false);
    if (waiters.isEmpty()) {
      buckets.remove(scope, bucket);
      return;
    }
    List<Target> targets = new ArrayList<>();
    Map<String, Waiter> byAlias = new LinkedHashMap<>();
    for (Waiter waiter : waiters) {
      targets.add(waiter.target());
      byAlias.put(waiter.target().alias(), waiter);
    }
    try {
      Map<String, RepositoryObservation> loaded =
          batch.fetch(bucket.origin(), bucket.permitJob(), targets);
      for (Map.Entry<String, Waiter> e : byAlias.entrySet()) {
        RepositoryObservation value = loaded.get(e.getKey());
        if (value != null) {
          e.getValue().future().complete(value);
        } else {
          e.getValue()
              .future()
              .complete(rest.repository(bucket.origin(), bucket.permitJob()));
        }
      }
    } catch (RuntimeException error) {
      for (Waiter waiter : waiters) {
        waiter.future().completeExceptionally(error);
      }
    } finally {
      buckets.remove(scope, bucket);
    }
  }

  static String scopeKey(String origin, JobRequest job) {
    String context =
        job.authorization() == null ? "legacy" : Objects.toString(job.authorization().context(), "");
    String credential =
        job.authorization() == null
            ? "legacy"
            : Objects.toString(job.authorization().credentialRef(), "");
    return origin + "|" + context + "|" + credential;
  }

  @Override
  public void destroy() {
    scheduler.shutdownNow();
  }

  record Waiter(Target target, CompletableFuture<RepositoryObservation> future) {}

  static final class Bucket {
    private final String origin;
    private final JobRequest permitJob;
    private final List<Waiter> pending;
    private final AtomicBoolean scheduled = new AtomicBoolean();

    Bucket(String origin, JobRequest permitJob, List<Waiter> pending) {
      this.origin = origin;
      this.permitJob = permitJob;
      this.pending = pending;
    }

    String origin() {
      return origin;
    }

    JobRequest permitJob() {
      return permitJob;
    }
  }
}

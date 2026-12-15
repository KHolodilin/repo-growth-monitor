package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchClient.BatchOutcome;
import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchQuery.Target;
import com.kholodilin.collector.model.GitHubNotFoundException;
import com.kholodilin.collector.model.GitHubPermissionDeniedException;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.util.GraphQLPartialAliasOutcomes;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
 * is origin + credential context; private scopes never mix clients. Partial alias outcomes keep
 * successful siblings, fail terminal aliases without REST fallback, and retry only transient
 * aliases once (IT30).
 */
@Component
@Slf4j
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled",
      "collector.execution.graphql-batch.enabled"
    },
    havingValue = "true",
    matchIfMissing = true)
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
    CompletableFuture<RepositoryObservation> future = enqueue(origin, job);
    return awaitOrFallback(origin, job, future);
  }

  private CompletableFuture<RepositoryObservation> enqueue(String origin, JobRequest job) {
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
      bucket.pending.add(new Waiter(target, job, future));
      if (bucket.pending.size() >= GraphQLRepositoryBatchQuery.DEFAULT_MAX_TARGETS) {
        flushLocked(scope, bucket);
      } else if (bucket.scheduled.compareAndSet(false, true)) {
        scheduler.schedule(() -> flush(scope), window.toMillis(), TimeUnit.MILLISECONDS);
      }
    }
    return future;
  }

  private RepositoryObservation awaitOrFallback(
      String origin, JobRequest job, CompletableFuture<RepositoryObservation> future) {
    try {
      return future.get(Math.max(window.toMillis() + 5_000L, 10_000L), TimeUnit.MILLISECONDS);
    } catch (Exception failure) {
      return rethrowKnownOrFallback(origin, job, failure);
    }
  }

  private RepositoryObservation rethrowKnownOrFallback(
      String origin, JobRequest job, Exception failure) {
    Throwable cause = failure.getCause() == null ? failure : failure.getCause();
    if (cause instanceof GitHubPermissionDeniedException denied) {
      throw denied;
    }
    if (cause instanceof GitHubNotFoundException missing) {
      throw missing;
    }
    if (cause instanceof RuntimeException runtime) {
      throw runtime;
    }
    log.warn("GraphQL repository batch join failed; falling back to REST origin={}", origin);
    return rest.repository(origin, job);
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
    Map<String, Waiter> byAlias = indexByAlias(waiters);
    List<Target> targets = waiters.stream().map(Waiter::target).toList();
    try {
      applyBatch(bucket, byAlias, targets);
      completeRemainingWithRest(bucket, waiters);
    } catch (RuntimeException error) {
      failPending(waiters, error);
    } finally {
      buckets.remove(scope, bucket);
    }
  }

  private void applyBatch(Bucket bucket, Map<String, Waiter> byAlias, List<Target> targets) {
    BatchOutcome first = batch.fetchOutcome(bucket.origin(), bucket.permitJob(), targets);
    completeSuccesses(byAlias, first.observations());
    Map<String, String> errors = first.errorsByAlias();
    failTerminal(byAlias, errors);
    retryTransientAliases(bucket, byAlias, targets, errors);
  }

  private void retryTransientAliases(
      Bucket bucket,
      Map<String, Waiter> byAlias,
      List<Target> targets,
      Map<String, String> errors) {
    List<String> retryAliases = GraphQLPartialAliasOutcomes.aliasesToRetry(errors);
    if (retryAliases.isEmpty()) {
      return;
    }
    List<Target> retryTargets =
        targets.stream().filter(t -> retryAliases.contains(t.alias())).toList();
    BatchOutcome second = batch.fetchOutcome(bucket.origin(), bucket.permitJob(), retryTargets);
    completeSuccesses(byAlias, second.observations());
    failTerminal(byAlias, second.errorsByAlias());
    for (String alias : retryAliases) {
      Waiter waiter = byAlias.get(alias);
      if (waiter != null && !waiter.future().isDone()) {
        // Transient alias still missing after one isolated retry — REST for that job only.
        waiter.future().complete(rest.repository(bucket.origin(), waiter.job()));
      }
    }
  }

  private void completeRemainingWithRest(Bucket bucket, List<Waiter> waiters) {
    for (Waiter waiter : waiters) {
      if (!waiter.future().isDone()) {
        waiter.future().complete(rest.repository(bucket.origin(), waiter.job()));
      }
    }
  }

  private static void failPending(List<Waiter> waiters, RuntimeException error) {
    for (Waiter waiter : waiters) {
      if (!waiter.future().isDone()) {
        waiter.future().completeExceptionally(error);
      }
    }
  }

  private static Map<String, Waiter> indexByAlias(List<Waiter> waiters) {
    Map<String, Waiter> byAlias = new LinkedHashMap<>();
    for (Waiter waiter : waiters) {
      byAlias.put(waiter.target().alias(), waiter);
    }
    return byAlias;
  }

  private static void completeSuccesses(
      Map<String, Waiter> byAlias, Map<String, RepositoryObservation> loaded) {
    for (Map.Entry<String, RepositoryObservation> e : loaded.entrySet()) {
      Waiter waiter = byAlias.get(e.getKey());
      if (waiter != null && !waiter.future().isDone()) {
        waiter.future().complete(e.getValue());
      }
    }
  }

  private static void failTerminal(Map<String, Waiter> byAlias, Map<String, String> errors) {
    for (String alias : GraphQLPartialAliasOutcomes.terminalAliases(errors)) {
      Waiter waiter = byAlias.get(alias);
      if (waiter == null || waiter.future().isDone()) {
        continue;
      }
      String message = errors.get(alias);
      waiter.future().completeExceptionally(terminalFailure(message));
    }
  }

  static RuntimeException terminalFailure(String message) {
    String m = message == null ? "" : message.toLowerCase(Locale.ROOT);
    if (m.contains("could not resolve") || m.contains("not found")) {
      return new GitHubNotFoundException();
    }
    return new GitHubPermissionDeniedException();
  }

  static String scopeKey(String origin, JobRequest job) {
    String context =
        job.authorization() == null
            ? "legacy"
            : Objects.toString(job.authorization().context(), "");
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

  record Waiter(Target target, JobRequest job, CompletableFuture<RepositoryObservation> future) {}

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

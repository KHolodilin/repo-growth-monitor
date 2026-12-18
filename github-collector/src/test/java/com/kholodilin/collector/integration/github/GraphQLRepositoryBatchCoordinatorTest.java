package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.model.github.RepositoryObservation;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class GraphQLRepositoryBatchCoordinatorTest {
  private GraphQLRepositoryBatchCoordinator coordinator;

  @AfterEach
  void tearDown() {
    if (coordinator != null) {
      coordinator.destroy();
    }
  }

  @Test
  void coalescesConcurrentJobsIntoOneBatchFetch() throws Exception {
    GraphQLRepositoryBatchClient batch = mock(GraphQLRepositoryBatchClient.class);
    AssignedGithubClient rest = mock(AssignedGithubClient.class);
    AtomicInteger fetches = new AtomicInteger();
    when(batch.fetchOutcome(eq("rgm"), any(JobRequest.class), anyList()))
        .thenAnswer(inv -> {
          fetches.incrementAndGet();
          @SuppressWarnings("unchecked")
          List<GraphQLRepositoryBatchQuery.Target> targets = inv.getArgument(2);
          java.util.LinkedHashMap<String, RepositoryObservation> out =
              new java.util.LinkedHashMap<>();
          for (int i = 0; i < targets.size(); i++) {
            GraphQLRepositoryBatchQuery.Target t = targets.get(i);
            out.put(t.alias(), observation(t.owner() + "/" + t.name(), i + 1L));
          }
          return new GraphQLRepositoryBatchClient.BatchOutcome(Map.copyOf(out), Map.of());
        });
    coordinator = new GraphQLRepositoryBatchCoordinator(batch, rest, Duration.ofMillis(30), true);
    ExecutorService pool = Executors.newFixedThreadPool(3);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<RepositoryObservation>> futures =
        List.of(
            pool.submit(() -> {
              start.await();
              return coordinator.repository("rgm", job("a", "one"));
            }),
            pool.submit(() -> {
              start.await();
              return coordinator.repository("rgm", job("b", "two"));
            }),
            pool.submit(() -> {
              start.await();
              return coordinator.repository("rgm", job("c", "three"));
            }));
    start.countDown();
    assertThat(futures.get(0).get(5, TimeUnit.SECONDS).fullName()).isEqualTo("a/one");
    assertThat(futures.get(1).get(5, TimeUnit.SECONDS).fullName()).isEqualTo("b/two");
    assertThat(futures.get(2).get(5, TimeUnit.SECONDS).fullName()).isEqualTo("c/three");
    assertThat(fetches.get()).isEqualTo(1);
    verify(batch, times(1)).fetchOutcome(eq("rgm"), any(JobRequest.class), anyList());
    pool.shutdownNow();
  }

  @Test
  void terminalFailureClassifierMapsMessages() {
    assertThat(GraphQLRepositoryBatchCoordinator.terminalFailure("FORBIDDEN"))
        .isInstanceOf(com.kholodilin.collector.model.GitHubPermissionDeniedException.class);
    assertThat(
            GraphQLRepositoryBatchCoordinator.terminalFailure("could not resolve to a Repository"))
        .isInstanceOf(com.kholodilin.collector.model.GitHubNotFoundException.class);
    assertThat(GraphQLRepositoryBatchCoordinator.terminalFailure("NOT FOUND"))
        .isInstanceOf(com.kholodilin.collector.model.GitHubNotFoundException.class);
    assertThat(GraphQLRepositoryBatchCoordinator.terminalFailure(null))
        .isInstanceOf(com.kholodilin.collector.model.GitHubPermissionDeniedException.class);
  }

  @Test
  void partialAliasTerminalFailsWithoutRestWhileRetryableGetsSecondFetch() throws Exception {
    GraphQLRepositoryBatchClient batch = mock(GraphQLRepositoryBatchClient.class);
    AssignedGithubClient rest = mock(AssignedGithubClient.class);
    AtomicInteger fetches = new AtomicInteger();
    when(batch.fetchOutcome(eq("rgm"), any(JobRequest.class), anyList()))
        .thenAnswer(inv -> {
          int n = fetches.incrementAndGet();
          @SuppressWarnings("unchecked")
          List<GraphQLRepositoryBatchQuery.Target> targets = inv.getArgument(2);
          java.util.LinkedHashMap<String, RepositoryObservation> obs =
              new java.util.LinkedHashMap<>();
          java.util.LinkedHashMap<String, String> errors = new java.util.LinkedHashMap<>();
          for (GraphQLRepositoryBatchQuery.Target t : targets) {
            if ("two".equals(t.name())) {
              errors.put(t.alias(), "FORBIDDEN");
            } else if ("three".equals(t.name())) {
              if (n == 1) {
                errors.put(t.alias(), "rate limit exceeded");
              } else {
                obs.put(t.alias(), observation(t.owner() + "/" + t.name(), 3L));
              }
            } else {
              obs.put(t.alias(), observation(t.owner() + "/" + t.name(), 1L));
            }
          }
          return new GraphQLRepositoryBatchClient.BatchOutcome(Map.copyOf(obs), Map.copyOf(errors));
        });
    coordinator = new GraphQLRepositoryBatchCoordinator(batch, rest, Duration.ofMillis(40), true);
    ExecutorService pool = Executors.newFixedThreadPool(3);
    CountDownLatch start = new CountDownLatch(1);
    Future<RepositoryObservation> ok =
        pool.submit(() -> {
          start.await();
          return coordinator.repository("rgm", job("a", "one"));
        });
    Future<RepositoryObservation> denied =
        pool.submit(() -> {
          start.await();
          return coordinator.repository("rgm", job("b", "two"));
        });
    Future<RepositoryObservation> slow =
        pool.submit(() -> {
          start.await();
          return coordinator.repository("rgm", job("c", "three"));
        });
    start.countDown();
    assertThat(ok.get(5, TimeUnit.SECONDS).fullName()).isEqualTo("a/one");
    assertThat(slow.get(5, TimeUnit.SECONDS).fullName()).isEqualTo("c/three");
    assertThatThrownBy(() -> denied.get(5, TimeUnit.SECONDS))
        .hasCauseInstanceOf(com.kholodilin.collector.model.GitHubPermissionDeniedException.class);
    assertThat(fetches.get()).isEqualTo(2);
    verify(rest, never()).repository(anyString(), any());
    pool.shutdownNow();
  }

  @Test
  void retryableStillMissingFallsBackToRestForThatAlias() throws Exception {
    GraphQLRepositoryBatchClient batch = mock(GraphQLRepositoryBatchClient.class);
    AssignedGithubClient rest = mock(AssignedGithubClient.class);
    RepositoryObservation fromRest = observation("a/one", 99L);
    when(rest.repository(eq("rgm"), any(JobRequest.class))).thenReturn(fromRest);
    when(batch.fetchOutcome(eq("rgm"), any(JobRequest.class), anyList()))
        .thenAnswer(inv -> {
          @SuppressWarnings("unchecked")
          List<GraphQLRepositoryBatchQuery.Target> targets = inv.getArgument(2);
          java.util.LinkedHashMap<String, String> errors = new java.util.LinkedHashMap<>();
          for (GraphQLRepositoryBatchQuery.Target t : targets) {
            errors.put(t.alias(), "rate limit exceeded");
          }
          return new GraphQLRepositoryBatchClient.BatchOutcome(Map.of(), Map.copyOf(errors));
        })
        .thenAnswer(inv -> new GraphQLRepositoryBatchClient.BatchOutcome(Map.of(), Map.of()));
    coordinator = new GraphQLRepositoryBatchCoordinator(batch, rest, Duration.ofMillis(20), true);
    assertThat(coordinator.repository("rgm", job("a", "one"))).isSameAs(fromRest);
    verify(rest, times(1)).repository(eq("rgm"), any(JobRequest.class));
  }

  @Test
  void batchRuntimeFailureSurfacesAsRuntime() {
    GraphQLRepositoryBatchClient batch = mock(GraphQLRepositoryBatchClient.class);
    AssignedGithubClient rest = mock(AssignedGithubClient.class);
    when(batch.fetchOutcome(eq("rgm"), any(JobRequest.class), anyList()))
        .thenThrow(new IllegalStateException("graphql down"));
    coordinator = new GraphQLRepositoryBatchCoordinator(batch, rest, Duration.ofMillis(20), true);
    assertThatThrownBy(() -> coordinator.repository("rgm", job("a", "one")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("graphql down");
    verify(rest, never()).repository(anyString(), any());
  }

  @Test
  void notFoundTerminalSurfacesWithoutRest() {
    GraphQLRepositoryBatchClient batch = mock(GraphQLRepositoryBatchClient.class);
    AssignedGithubClient rest = mock(AssignedGithubClient.class);
    when(batch.fetchOutcome(eq("rgm"), any(JobRequest.class), anyList()))
        .thenAnswer(inv -> {
          @SuppressWarnings("unchecked")
          List<GraphQLRepositoryBatchQuery.Target> targets = inv.getArgument(2);
          return new GraphQLRepositoryBatchClient.BatchOutcome(
              Map.of(), Map.of(targets.getFirst().alias(), "could not resolve to a Repository"));
        });
    coordinator = new GraphQLRepositoryBatchCoordinator(batch, rest, Duration.ofMillis(20), true);
    assertThatThrownBy(() -> coordinator.repository("rgm", job("a", "one")))
        .isInstanceOf(com.kholodilin.collector.model.GitHubNotFoundException.class);
    verify(rest, never()).repository(anyString(), any());
  }

  @Test
  void nullRepositoryFallsBackToRest() {
    GraphQLRepositoryBatchClient batch = mock(GraphQLRepositoryBatchClient.class);
    AssignedGithubClient rest = mock(AssignedGithubClient.class);
    RepositoryObservation expected = observation("acme/one", 9L);
    when(rest.repository(eq("rgm"), any(JobRequest.class))).thenReturn(expected);
    coordinator = new GraphQLRepositoryBatchCoordinator(batch, rest, Duration.ofMillis(10), true);
    JobRequest noRepo =
        new JobRequest(
            2,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            TaskType.DISCOVER_REPOSITORIES,
            null,
            LocalDate.parse("2026-12-15"),
            1L,
            Parameters.repository(),
            "rgm-results",
            Instant.parse("2027-01-01T00:00:00Z"),
            new AuthorizationScope("ctx", "cred"));
    assertThat(coordinator.repository("rgm", noRepo)).isSameAs(expected);
    verify(batch, never()).fetchOutcome(anyString(), any(), anyList());
  }

  @Test
  void disabledFallsBackToRest() {
    GraphQLRepositoryBatchClient batch = mock(GraphQLRepositoryBatchClient.class);
    AssignedGithubClient rest = mock(AssignedGithubClient.class);
    RepositoryObservation expected = observation("acme/one", 9L);
    when(rest.repository(eq("rgm"), any(JobRequest.class))).thenReturn(expected);
    coordinator = new GraphQLRepositoryBatchCoordinator(batch, rest, Duration.ofMillis(10), false);
    assertThat(coordinator.repository("rgm", job("acme", "one"))).isSameAs(expected);
  }

  @Test
  void scopeKeyIsolatesAuthorizationContexts() {
    JobRequest a = job("acme", "one", new AuthorizationScope("tenant-a", "cred-a"));
    JobRequest b = job("acme", "one", new AuthorizationScope("tenant-b", "cred-b"));
    assertThat(GraphQLRepositoryBatchCoordinator.scopeKey("rgm", a))
        .isNotEqualTo(GraphQLRepositoryBatchCoordinator.scopeKey("rgm", b));
    assertThat(GraphQLRepositoryBatchCoordinator.scopeKey("rgm", job("acme", "one", null)))
        .contains("legacy");
  }

  @Test
  void pathlessSharedErrorDoesNotFanOutToRest() {
    GraphQLRepositoryBatchClient batch = mock(GraphQLRepositoryBatchClient.class);
    AssignedGithubClient rest = mock(AssignedGithubClient.class);
    when(batch.fetchOutcome(eq("rgm"), any(JobRequest.class), anyList()))
        .thenReturn(
            new GraphQLRepositoryBatchClient.BatchOutcome(
                Map.of(), Map.of(), "Something went wrong"));
    coordinator = new GraphQLRepositoryBatchCoordinator(batch, rest, Duration.ofMillis(10), true);
    assertThatThrownBy(() -> coordinator.repository("rgm", job("a", "one")))
        .isInstanceOf(com.kholodilin.collector.model.GitHubPermissionDeniedException.class);
    verify(rest, never()).repository(anyString(), any());
  }

  @Test
  void secondEnqueueDuringHttpIsNotDropped() throws Exception {
    GraphQLRepositoryBatchClient batch = mock(GraphQLRepositoryBatchClient.class);
    AssignedGithubClient rest = mock(AssignedGithubClient.class);
    CountDownLatch inHttp = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    AtomicInteger fetches = new AtomicInteger();
    when(batch.fetchOutcome(eq("rgm"), any(JobRequest.class), anyList()))
        .thenAnswer(inv -> {
          int n = fetches.incrementAndGet();
          if (n == 1) {
            inHttp.countDown();
            assertThat(release.await(3, TimeUnit.SECONDS)).isTrue();
          }
          @SuppressWarnings("unchecked")
          List<GraphQLRepositoryBatchQuery.Target> targets = inv.getArgument(2);
          java.util.LinkedHashMap<String, RepositoryObservation> out =
              new java.util.LinkedHashMap<>();
          for (GraphQLRepositoryBatchQuery.Target target : targets) {
            out.put(target.alias(), observation(target.owner() + "/" + target.name(), 1L));
          }
          return new GraphQLRepositoryBatchClient.BatchOutcome(Map.copyOf(out), Map.of());
        });
    coordinator = new GraphQLRepositoryBatchCoordinator(batch, rest, Duration.ofMillis(15), true);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    Future<RepositoryObservation> first =
        pool.submit(() -> coordinator.repository("rgm", job("a", "one")));
    assertThat(inHttp.await(3, TimeUnit.SECONDS)).isTrue();
    Future<RepositoryObservation> second =
        pool.submit(() -> coordinator.repository("rgm", job("b", "two")));
    release.countDown();
    assertThat(first.get(5, TimeUnit.SECONDS).fullName()).isEqualTo("a/one");
    assertThat(second.get(5, TimeUnit.SECONDS).fullName()).isEqualTo("b/two");
    assertThat(fetches.get()).isGreaterThanOrEqualTo(2);
    verify(rest, never()).repository(anyString(), any());
    pool.shutdownNow();
  }

  private static JobRequest job(String owner, String name) {
    return job(owner, name, new AuthorizationScope("ctx", "cred"));
  }

  private static JobRequest job(String owner, String name, AuthorizationScope auth) {
    return new JobRequest(
        2,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.STATS,
        new RepositoryTarget("1", owner, name),
        LocalDate.parse("2026-12-15"),
        1L,
        Parameters.repository(),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        auth);
  }

  private static RepositoryObservation observation(String fullName, long stars) {
    String[] parts = fullName.split("/");
    return new RepositoryObservation(
        "1",
        parts[1],
        fullName,
        null,
        false,
        "public",
        "main",
        "Java",
        false,
        false,
        stars,
        1L,
        0L,
        0L,
        null,
        null,
        null,
        null,
        new RepositoryObservation.OwnerObservation("9", parts[0], "User", null, null),
        List.of(),
        null,
        null);
  }
}

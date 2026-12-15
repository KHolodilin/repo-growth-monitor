package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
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
    when(batch.fetch(eq("rgm"), any(JobRequest.class), anyList()))
        .thenAnswer(
            inv -> {
              fetches.incrementAndGet();
              @SuppressWarnings("unchecked")
              List<GraphQLRepositoryBatchQuery.Target> targets = inv.getArgument(2);
              Map.Entry<String, RepositoryObservation>[] entries =
                  new Map.Entry[targets.size()];
              for (int i = 0; i < targets.size(); i++) {
                GraphQLRepositoryBatchQuery.Target t = targets.get(i);
                entries[i] =
                    Map.entry(t.alias(), observation(t.owner() + "/" + t.name(), i + 1L));
              }
              return Map.ofEntries(entries);
            });
    coordinator =
        new GraphQLRepositoryBatchCoordinator(batch, rest, Duration.ofMillis(30), true);
    ExecutorService pool = Executors.newFixedThreadPool(3);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<RepositoryObservation>> futures =
        List.of(
            pool.submit(
                () -> {
                  start.await();
                  return coordinator.repository("rgm", job("a", "one"));
                }),
            pool.submit(
                () -> {
                  start.await();
                  return coordinator.repository("rgm", job("b", "two"));
                }),
            pool.submit(
                () -> {
                  start.await();
                  return coordinator.repository("rgm", job("c", "three"));
                }));
    start.countDown();
    assertThat(futures.get(0).get(5, TimeUnit.SECONDS).fullName()).isEqualTo("a/one");
    assertThat(futures.get(1).get(5, TimeUnit.SECONDS).fullName()).isEqualTo("b/two");
    assertThat(futures.get(2).get(5, TimeUnit.SECONDS).fullName()).isEqualTo("c/three");
    assertThat(fetches.get()).isEqualTo(1);
    verify(batch, times(1)).fetch(eq("rgm"), any(JobRequest.class), anyList());
    pool.shutdownNow();
  }

  @Test
  void disabledFallsBackToRest() {
    GraphQLRepositoryBatchClient batch = mock(GraphQLRepositoryBatchClient.class);
    AssignedGithubClient rest = mock(AssignedGithubClient.class);
    RepositoryObservation expected = observation("acme/one", 9L);
    when(rest.repository(eq("rgm"), any(JobRequest.class))).thenReturn(expected);
    coordinator =
        new GraphQLRepositoryBatchCoordinator(batch, rest, Duration.ofMillis(10), false);
    assertThat(coordinator.repository("rgm", job("acme", "one"))).isSameAs(expected);
  }

  @Test
  void scopeKeyIsolatesAuthorizationContexts() {
    JobRequest a =
        job(
            "acme",
            "one",
            new AuthorizationScope("tenant-a", "cred-a"));
    JobRequest b =
        job(
            "acme",
            "one",
            new AuthorizationScope("tenant-b", "cred-b"));
    assertThat(GraphQLRepositoryBatchCoordinator.scopeKey("rgm", a))
        .isNotEqualTo(GraphQLRepositoryBatchCoordinator.scopeKey("rgm", b));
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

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
import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchQuery.Target;
import com.kholodilin.collector.model.github.RepositoryObservation;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * IT28-shaped: parallel STATS-shaped collectors on two nodes coalesce into one GraphQL batch for the
 * same repository scope and yield independent correct observations.
 */
class SharedRepositoryLoadITTest {
  private GraphQLRepositoryBatchCoordinator coordinator;

  @AfterEach
  void tearDown() {
    if (coordinator != null) {
      coordinator.destroy();
    }
  }

  @Test
  void twoNodesShareOnePhysicalGraphqlLoad() throws Exception {
    GraphQLRepositoryBatchClient batch = mock(GraphQLRepositoryBatchClient.class);
    AssignedGithubClient rest = mock(AssignedGithubClient.class);
    AtomicInteger fetches = new AtomicInteger();
    when(batch.fetchOutcome(eq("rgm"), any(JobRequest.class), anyList()))
        .thenAnswer(
            inv -> {
              fetches.incrementAndGet();
              @SuppressWarnings("unchecked")
              List<Target> targets = inv.getArgument(2);
              java.util.LinkedHashMap<String, RepositoryObservation> out = new java.util.LinkedHashMap<>();
              for (Target t : targets) {
                out.put(t.alias(), observation(t.owner() + "/" + t.name()));
              }
              return new GraphQLRepositoryBatchClient.BatchOutcome(Map.copyOf(out), Map.of());
            });
    coordinator = new GraphQLRepositoryBatchCoordinator(batch, rest, Duration.ofMillis(40), true);
    GitHubSimulatorJournal journal = new GitHubSimulatorJournal();
    Instant t0 = Instant.parse("2026-06-01T12:00:00Z");

    ExecutorService pool = Executors.newFixedThreadPool(2);
    AuthorizationScope scope = new AuthorizationScope("ctx", "shared-cred");
    JobRequest statsA = job(TaskType.STATS, scope);
    JobRequest growthB = job(TaskType.GROWTH_EVENTS, scope);
    CompletableFuture<RepositoryObservation> fa =
        CompletableFuture.supplyAsync(() -> coordinator.repository("rgm", statsA), pool);
    CompletableFuture<RepositoryObservation> fb =
        CompletableFuture.supplyAsync(() -> coordinator.repository("rgm", growthB), pool);

    RepositoryObservation a = fa.get(8, TimeUnit.SECONDS);
    RepositoryObservation b = fb.get(8, TimeUnit.SECONDS);
    journal.record(t0, "node-a", "graphql", "/graphql", null, 1, 200);

    assertThat(a.fullName()).isEqualTo("acme/app");
    assertThat(b.fullName()).isEqualTo("acme/app");
    assertThat(fetches.get()).isEqualTo(1);
    assertThat(journal.countPathPrefix("/graphql")).isEqualTo(1);
    verify(batch, times(1)).fetchOutcome(eq("rgm"), any(JobRequest.class), anyList());
    pool.shutdownNow();
  }

  private static JobRequest job(TaskType type, AuthorizationScope auth) {
    return new JobRequest(
        2,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        type,
        new RepositoryTarget("42", "acme", "app"),
        LocalDate.parse("2026-12-15"),
        1L,
        Parameters.repository(),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        auth);
  }

  private static RepositoryObservation observation(String fullName) {
    String[] parts = fullName.split("/");
    return new RepositoryObservation(
        "42",
        parts[1],
        fullName,
        null,
        false,
        "public",
        "main",
        "Go",
        false,
        false,
        10L,
        2L,
        1L,
        0L,
        null,
        null,
        null,
        null,
        new RepositoryObservation.OwnerObservation("1", parts[0], "Organization", null, null),
        List.of(),
        null,
        null);
  }
}
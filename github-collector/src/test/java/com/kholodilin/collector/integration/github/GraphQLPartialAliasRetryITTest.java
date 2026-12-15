package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchQuery.Target;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.util.GraphQLPartialAliasOutcomes;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * IT30-shaped: one batch returns success, permission failure and transient failure — success kept,
 * terminal alias not retried, only retryable alias gets a second physical GraphQL POST.
 */
class GraphQLPartialAliasRetryITTest {
  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void retriesOnlyTransientAliasAndKeepsSuccessfulSibling() {
    GitHubSourceReader source = mock(GitHubSourceReader.class);
    AtomicInteger posts = new AtomicInteger();
    when(source.fetch(
            any(),
            any(),
            eq("repository-metrics-batch"),
            eq("POST"),
            eq("/graphql"),
            any(),
            anyBoolean()))
        .thenAnswer(inv -> {
          int n = posts.incrementAndGet();
          if (n == 1) {
            return firstBatch();
          }
          return retryBatch();
        });
    GraphQLRepositoryBatchClient client = new GraphQLRepositoryBatchClient(source, json);
    GitHubSimulatorJournal journal = new GitHubSimulatorJournal();
    Instant t0 = Instant.parse("2026-06-01T12:00:00Z");
    JobRequest permit = job();

    List<Target> targets =
        List.of(
            new Target("ok", "a", "one"),
            new Target("denied", "b", "two"),
            new Target("slow", "c", "three"));
    Map<String, RepositoryObservation> first = client.fetch("rgm", permit, targets);
    journal.record(t0, "node-a", "graphql", "/graphql", null, 1, 200);

    Map<String, String> errors = GraphQLRepositoryBatchMapper.errorsByAlias(firstBatch());
    assertThat(first).containsOnlyKeys("ok");
    assertThat(GraphQLPartialAliasOutcomes.terminalAliases(errors)).contains("denied");
    assertThat(GraphQLPartialAliasOutcomes.aliasesToRetry(errors)).containsExactly("slow");

    List<Target> retryTargets =
        targets.stream()
            .filter(t -> GraphQLPartialAliasOutcomes.aliasesToRetry(errors).contains(t.alias()))
            .toList();
    Map<String, RepositoryObservation> second = client.fetch("rgm", permit, retryTargets);
    journal.record(t0.plusMillis(1), "node-a", "graphql", "/graphql", null, 1, 200);

    assertThat(second).containsOnlyKeys("slow");
    assertThat(posts.get()).isEqualTo(2);
    assertThat(journal.countResource("graphql")).isEqualTo(2);
    verify(source, times(2))
        .fetch(
            any(),
            any(),
            eq("repository-metrics-batch"),
            eq("POST"),
            eq("/graphql"),
            any(),
            anyBoolean());
  }

  private JsonNode firstBatch() {
    return json.readTree(
        """
        {
          "data": {
            "ok": {
              "databaseId": 1,
              "name": "one",
              "nameWithOwner": "a/one",
              "isPrivate": false,
              "isFork": false,
              "isArchived": false,
              "stargazerCount": 8,
              "watchers": { "totalCount": 2 },
              "forkCount": 1,
              "issues": { "totalCount": 0 },
              "owner": { "databaseId": 9, "login": "a", "__typename": "User" }
            },
            "denied": null,
            "slow": null
          },
          "errors": [
            { "message": "FORBIDDEN", "path": ["denied"] },
            { "message": "rate limit exceeded", "path": ["slow"] }
          ]
        }
        """);
  }

  private JsonNode retryBatch() {
    return json.readTree(
        """
        {
          "data": {
            "slow": {
              "databaseId": 3,
              "name": "three",
              "nameWithOwner": "c/three",
              "isPrivate": false,
              "isFork": false,
              "isArchived": false,
              "stargazerCount": 1,
              "forkCount": 0,
              "issues": { "totalCount": 0 },
              "owner": { "databaseId": 9, "login": "c", "__typename": "User" }
            }
          }
        }
        """);
  }

  private static JobRequest job() {
    return new JobRequest(
        2,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.STATS,
        new RepositoryTarget("1", "a", "one"),
        LocalDate.parse("2026-12-15"),
        1L,
        Parameters.repository(),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        null);
  }
}

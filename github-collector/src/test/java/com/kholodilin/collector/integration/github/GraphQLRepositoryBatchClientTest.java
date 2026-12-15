package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchQuery.Target;
import com.kholodilin.collector.model.github.RepositoryObservation;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class GraphQLRepositoryBatchClientTest {
  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void fetchPostsOneGraphqlDocumentAndMapsAliases() {
    GitHubSourceReader source = mock(GitHubSourceReader.class);
    JsonNode response =
        json.readTree(
            """
            {
              "data": {
                "r0": {
                  "databaseId": 11,
                  "name": "one",
                  "nameWithOwner": "acme/one",
                  "isPrivate": false,
                  "isFork": false,
                  "isArchived": false,
                  "stargazerCount": 5,
                  "watchers": { "totalCount": 4 },
                  "forkCount": 2,
                  "issues": { "totalCount": 1 },
                  "owner": { "databaseId": 9, "login": "acme", "__typename": "Organization" }
                }
              }
            }
            """);
    when(source.fetch(
            eq("rgm"),
            any(JobRequest.class),
            eq("repository-metrics-batch"),
            eq("POST"),
            eq("/graphql"),
            anyString(),
            eq(false)))
        .thenReturn(response);
    GraphQLRepositoryBatchClient client = new GraphQLRepositoryBatchClient(source, json);
    Map<String, RepositoryObservation> out =
        client.fetch("rgm", job(), List.of(new Target("r0", "acme", "one")));
    assertThat(out).containsOnlyKeys("r0");
    assertThat(out.get("r0").stars()).isEqualTo(5L);
    assertThat(out.get("r0").watchers()).isEqualTo(4L);
    verify(source)
        .fetch(
            eq("rgm"),
            any(JobRequest.class),
            eq("repository-metrics-batch"),
            eq("POST"),
            eq("/graphql"),
            anyString(),
            eq(false));
  }

  @Test
  void fetchDropsAliasesNamedInErrors() {
    GitHubSourceReader source = mock(GitHubSourceReader.class);
    when(source.fetch(anyString(), any(), anyString(), anyString(), anyString(), any(), anyBoolean()))
        .thenReturn(
            json.readTree(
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
                      "stargazerCount": 1,
                      "forkCount": 0,
                      "issues": { "totalCount": 0 },
                      "owner": { "databaseId": 2, "login": "a", "__typename": "User" }
                    },
                    "bad": null
                  },
                  "errors": [{ "message": "denied", "path": ["bad"] }]
                }
                """));
    GraphQLRepositoryBatchClient client = new GraphQLRepositoryBatchClient(source, json);
    Map<String, RepositoryObservation> out =
        client.fetch(
            "rgm",
            job(),
            List.of(new Target("ok", "a", "one"), new Target("bad", "b", "two")));
    assertThat(out).containsOnlyKeys("ok");
  }

  @Test
  void partitionSplitsAboveMaxTargets() {
    GraphQLRepositoryBatchClient client =
        new GraphQLRepositoryBatchClient(mock(GitHubSourceReader.class), json);
    List<Target> targets = new ArrayList<>();
    for (int i = 0; i < 11; i++) {
      targets.add(new Target("r" + i, "o", "n" + i));
    }
    List<List<Target>> parts = client.partition(targets);
    assertThat(parts).hasSize(2);
    assertThat(parts.get(0)).hasSize(10);
    assertThat(parts.get(1)).hasSize(1);
    assertThatThrownBy(() -> client.fetch("rgm", job(), targets))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static JobRequest job() {
    return new JobRequest(
        2,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.STATS,
        new RepositoryTarget("1", "acme", "one"),
        LocalDate.parse("2026-12-15"),
        1L,
        Parameters.repository(),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        null);
  }
}

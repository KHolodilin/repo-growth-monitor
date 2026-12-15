package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchQuery.Target;
import com.kholodilin.collector.model.github.RepositoryObservation;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** U22 — preserve successful GraphQL aliases when siblings fail. */
class GraphQLRepositoryBatchMapperTest {
  JsonMapper json = JsonMapper.builder().build();

  @Test
  void keepsValidAliasWhenSiblingHasPathError() {
    JsonNode root =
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
                  "stargazerCount": 4,
                  "forkCount": 0,
                  "issues": { "totalCount": 0 },
                  "owner": { "databaseId": 2, "login": "a", "__typename": "User" }
                },
                "bad": null
              },
              "errors": [{ "message": "FORBIDDEN", "path": ["bad"] }]
            }
            """);
    List<Target> targets = List.of(new Target("ok", "a", "one"), new Target("bad", "b", "two"));
    Map<String, RepositoryObservation> mapped = GraphQLRepositoryBatchMapper.map(root, targets);
    Map<String, String> errors = GraphQLRepositoryBatchMapper.errorsByAlias(root);
    assertThat(mapped).containsOnlyKeys("ok");
    assertThat(mapped.get("ok").stars()).isEqualTo(4);
    assertThat(errors).containsEntry("bad", "FORBIDDEN");
  }

  @Test
  void skipsNullAndMissingFieldsWithoutWipingSiblings() {
    JsonNode root =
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
                  "stargazerCount": 0,
                  "forkCount": 0,
                  "issues": { "totalCount": 0 },
                  "owner": { "databaseId": 2, "login": "a", "__typename": "User" }
                },
                "gone": null
              }
            }
            """);
    Map<String, RepositoryObservation> mapped =
        GraphQLRepositoryBatchMapper.map(
            root, List.of(new Target("ok", "a", "one"), new Target("gone", "a", "gone")));
    assertThat(mapped).containsOnlyKeys("ok");
  }

  @Test
  void topLevelErrorWithoutPathDoesNotEraseMappedAliases() {
    JsonNode root =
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
                }
              },
              "errors": [{ "message": "Something went wrong" }]
            }
            """);
    Map<String, RepositoryObservation> mapped =
        GraphQLRepositoryBatchMapper.map(root, List.of(new Target("ok", "a", "one")));
    Map<String, String> errors = GraphQLRepositoryBatchMapper.errorsByAlias(root);
    assertThat(mapped).containsOnlyKeys("ok");
    assertThat(errors).isEmpty();
  }
}

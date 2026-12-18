package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchQuery.Target;
import com.kholodilin.collector.model.github.RepositoryObservation;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** U21/U22 — GraphQL batch formation and partial alias errors. */
class GraphQLRepositoryBatchQueryTest {
  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void buildsAliasedQueryForTenTargets() {
    List<Target> targets = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      targets.add(new Target("r" + i, "o" + i, "n" + i));
    }
    String document = GraphQLRepositoryBatchQuery.document(targets);
    assertThat(document).contains("r0:repository").contains("r9:repository");
    assertThat(document)
        .contains("... on User{databaseId}")
        .contains("... on Organization{databaseId}")
        .doesNotContain("owner{databaseId")
        .contains("pullRequests(states:OPEN){totalCount}");
    assertThat(GraphQLRepositoryBatchQuery.variables(targets)).hasSize(20);
  }

  @Test
  void rejectsMoreThanMaxTargets() {
    List<Target> targets = new ArrayList<>();
    for (int i = 0; i < 11; i++) {
      targets.add(new Target("r" + i, "o", "n" + i));
    }
    assertThatThrownBy(() -> GraphQLRepositoryBatchQuery.document(targets))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void keepsSuccessfulAliasesWhenSiblingErrors() {
    List<Target> targets = List.of(new Target("ok", "a", "one"), new Target("bad", "b", "two"));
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
                  "stargazerCount": 3,
                  "watchers": { "totalCount": 2 },
                  "forkCount": 1,
                  "issues": { "totalCount": 0 },
                  "owner": { "databaseId": 9, "login": "a", "__typename": "User" }
                },
                "bad": null
              },
              "errors": [
                { "message": "Could not resolve", "path": ["bad"] }
              ]
            }
            """);
    Map<String, RepositoryObservation> mapped = GraphQLRepositoryBatchMapper.map(root, targets);
    Map<String, String> errors = GraphQLRepositoryBatchMapper.errorsByAlias(root);
    assertThat(mapped).containsOnlyKeys("ok");
    assertThat(mapped.get("ok").stars()).isEqualTo(3L);
    assertThat(mapped.get("ok").watchers()).isEqualTo(2L);
    assertThat(errors).containsEntry("bad", "Could not resolve");
    assertThat(mapped.get("ok").topics()).isNull();
    assertThat(mapped.get("ok").openIssues()).isZero();
  }

  @Test
  void openPullRequestCountsTowardOpenIssues() {
    JsonNode root =
        json.readTree(
            """
            {"data":{"ok":{
              "databaseId":1,"name":"one","nameWithOwner":"a/one",
              "isPrivate":false,"isFork":false,"isArchived":false,
              "stargazerCount":1,"forkCount":0,
              "issues":{"totalCount":2},"pullRequests":{"totalCount":3},
              "owner":{"databaseId":9,"login":"a","__typename":"User"}
            }}}
            """);
    var mapped = GraphQLRepositoryBatchMapper.map(root, List.of(new Target("ok", "a", "one")));
    assertThat(mapped.get("ok").openIssues()).isEqualTo(5L);
  }

  @Test
  void pathlessErrorWithoutDataIsKept() {
    JsonNode root =
        json.readTree(
            """
            {"errors":[{"message":"Something went wrong"}]}
            """);
    assertThat(GraphQLRepositoryBatchMapper.sharedPathlessError(root))
        .isEqualTo("Something went wrong");
    assertThat(GraphQLRepositoryBatchMapper.errorsByAlias(root)).isEmpty();
    assertThat(GraphQLRepositoryBatchMapper.map(root, List.of(new Target("ok", "a", "one"))))
        .isEmpty();
  }
}

package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchQuery.Target;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.util.RepositoryMetricParity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * IT36-shaped: discovery and collection tolerate absent, null and zero {@code subscribers_count}
 * while preserving stars and watchers independently (branch nullable-watchers fix).
 */
class WatchersNullDiscoveryITTest {
  private final JsonMapper json = JsonMapper.builder().build();
  private final GitHubObservationMapper mapper =
      new GitHubObservationMapper(
          new RepositoryObservationMapping(),
          new IssuePullObservationMapping(),
          new ContentObservationMapping(),
          new TrafficSearchObservationMapping());

  @Test
  void restAllowsMissingWatchersField() {
    RepositoryObservation obs =
        mapper.repository(
            json.readTree(
                """
                {"id":9,"name":"repo","full_name":"o/repo","private":false,"fork":false,
                 "archived":false,"stargazers_count":1200,"forks_count":3,"open_issues_count":0}
                """));
    assertThat(obs.watchers()).isNull();
    assertThat(obs.stars()).isEqualTo(1200);
  }

  @Test
  void restMapsExplicitNullAndZeroWatchers() {
    RepositoryObservation explicitNull =
        mapper.repository(
            json.readTree(
                """
                {"id":9,"name":"repo","full_name":"o/repo","private":false,"fork":false,
                 "archived":false,"stargazers_count":1,"forks_count":0,"subscribers_count":null,
                 "open_issues_count":0}
                """));
    assertThat(explicitNull.watchers()).isNull();

    RepositoryObservation zero =
        mapper.repository(
            json.readTree(
                """
                {"id":9,"name":"repo","full_name":"o/repo","private":false,"fork":false,
                 "archived":false,"stargazers_count":99,"forks_count":1,"subscribers_count":0,
                 "open_issues_count":0}
                """));
    assertThat(zero.watchers()).isZero();
    assertThat(zero.stars()).isEqualTo(99);
  }

  @Test
  void graphqlBatchPreservesLargeStarsAndWatchersSeparately() {
    JsonNode root =
        json.readTree(
            """
            {
              "data": {
                "r0": {
                  "databaseId": 9,
                  "name": "repo",
                  "nameWithOwner": "o/repo",
                  "isPrivate": false,
                  "isFork": false,
                  "isArchived": false,
                  "stargazerCount": 50000,
                  "watchers": { "totalCount": 120 },
                  "forkCount": 8,
                  "issues": { "totalCount": 0 },
                  "owner": { "databaseId": 1, "login": "o", "__typename": "User" }
                }
              }
            }
            """);
    Map<String, RepositoryObservation> mapped =
        GraphQLRepositoryBatchMapper.map(root, List.of(new Target("r0", "o", "repo")));
    RepositoryObservation gql = mapped.get("r0");
    assertThat(gql.stars()).isEqualTo(50_000);
    assertThat(gql.watchers()).isEqualTo(120);

    RepositoryObservation rest =
        mapper.repository(
            json.readTree(
                """
                {"id":9,"name":"repo","full_name":"o/repo","private":false,"fork":false,
                 "archived":false,"stargazers_count":50000,"forks_count":8,
                 "subscribers_count":120,"open_issues_count":0}
                """));
    assertThat(RepositoryMetricParity.starsForksWatchersMatch(rest, gql)).isTrue();
  }

  @Test
  void graphqlNullWatchersDoesNotCollapseToZero() {
    JsonNode root =
        json.readTree(
            """
            {
              "data": {
                "r0": {
                  "databaseId": 9,
                  "name": "repo",
                  "nameWithOwner": "o/repo",
                  "isPrivate": false,
                  "isFork": false,
                  "isArchived": false,
                  "stargazerCount": 10,
                  "forkCount": 1,
                  "issues": { "totalCount": 0 },
                  "owner": { "databaseId": 1, "login": "o", "__typename": "User" }
                }
              }
            }
            """);
    RepositoryObservation gql =
        GraphQLRepositoryBatchMapper.map(
                root, List.of(new Target("r0", "o", "repo")))
            .get("r0");
    assertThat(gql.watchers()).isNull();
    assertThat(gql.stars()).isEqualTo(10);
  }
}
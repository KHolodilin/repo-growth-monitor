package com.kholodilin.repogrowth.catalog.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * PostgreSQL semantics for public HTML gating: visibility, publication flags, freshness, owner
 * scope, sorting and pagination. Removing a gate condition from production SQL must fail these
 * assertions.
 */
class PublicHtmlJdbcRepositoryIT extends AbstractPostgresTest {

  private static final long AGE_MS = 7L * 24 * 60 * 60 * 1000;

  @Autowired PublicHtmlJdbcRepository repository;
  @Autowired JdbcClient jdbc;

  long ownerId;
  long publicRepoId;
  long privateRepoId;
  long unverifiedRepoId;
  long unpublishedRepoId;

  @BeforeEach
  void seed() {
    wipeRepositoryData(jdbc);
    ownerId =
        jdbc.sql(
                """
                INSERT INTO github_owner (github_id, login, owner_type)
                VALUES (901, 'public-owner', 'USER') RETURNING id
                """)
            .query(Long.class)
            .single();
    publicRepoId =
        insertRepo(1001, "alpha", "PUBLIC", true, true, "clock_timestamp() - interval '1 hour'");
    privateRepoId =
        insertRepo(1002, "secret", "PRIVATE", true, true, "clock_timestamp() - interval '1 hour'");
    unverifiedRepoId =
        insertRepo(1003, "stale", "PUBLIC", true, true, "clock_timestamp() - interval '30 days'");
    unpublishedRepoId =
        insertRepo(1004, "hidden", "PUBLIC", false, false, "clock_timestamp() - interval '1 hour'");
  }

  @Test
  void scopedRepositoryIdsHonorVisibilityPublicationAndFreshness() {
    List<Long> ids =
        repository.scopedRepositoryIds(ownerId, null, "public_traffic_enabled", AGE_MS);
    assertThat(ids).containsExactly(publicRepoId);
    assertThat(ids).doesNotContain(privateRepoId, unverifiedRepoId, unpublishedRepoId);

    assertThat(
            repository.scopedRepositoryIds(ownerId, publicRepoId, "public_traffic_enabled", AGE_MS))
        .containsExactly(publicRepoId);
    assertThat(
            repository.scopedRepositoryIds(
                ownerId, privateRepoId, "public_traffic_enabled", AGE_MS))
        .isEmpty();
  }

  @Test
  void ownersDirectoryExcludesHiddenAndReservedAndPaginates() {
    long statsHiddenRepoId =
        insertRepo(
            1005, "stats-hidden", "PUBLIC", true, true, "clock_timestamp() - interval '1 hour'");
    jdbc.sql("UPDATE repository SET public_stats_enabled = FALSE WHERE id = :repo")
        .param("repo", statsHiddenRepoId)
        .update();
    jdbc.sql(
            """
            INSERT INTO repository_daily_stats (
              repository_id, stat_date, stars, forks, watchers, open_issues, contributors,
              contributor_logins_collected
            ) VALUES
              (:repo, CURRENT_DATE - 1, 11, 2, 3, 0, 1, true),
              (:hidden, CURRENT_DATE - 1, 1000, 1000, 1000, 0, 1, true)
            """)
        .param("repo", publicRepoId)
        .param("hidden", statsHiddenRepoId)
        .update();
    jdbc.sql(
            """
            INSERT INTO repository_daily_contributor_login (repository_id, stat_date, login)
            VALUES
              (:repo, CURRENT_DATE - 1, 'Alice'),
              (:hidden, CURRENT_DATE - 1, 'hidden-user')
            """)
        .param("repo", publicRepoId)
        .param("hidden", statsHiddenRepoId)
        .update();

    var page =
        repository.ownersDirectory("login", "asc", 0, 10, AGE_MS, Set.of("admin", "swagger"));
    assertThat(page).hasSize(1);
    assertThat(page.getFirst().get("login")).isEqualTo("public-owner");
    assertThat(page.getFirst().get("repositories")).isEqualTo(2L);
    assertThat(page.getFirst().get("stars")).isEqualTo(11L);
    assertThat(page.getFirst().get("contributors")).isEqualTo(1L);

    assertThat(
            repository.ownersDirectory("login", "asc", 1, 10, AGE_MS, Set.of("admin", "swagger")))
        .isEmpty();
  }

  @Test
  void parentDefinitionOrRunResolvesSearchAndTopicParents() {
    long queryId =
        jdbc.sql(
                """
                INSERT INTO search_query (repository_id, name, query, enabled, result_limit)
                VALUES (:repo, 'primary', 'lang:java', true, 50) RETURNING id
                """)
            .param("repo", publicRepoId)
            .query(Long.class)
            .single();
    long watchId =
        jdbc.sql(
                """
                INSERT INTO topic_watch (
                  repository_id, topic, language, sort, sort_order, enabled, result_limit
                ) VALUES (:repo, 'java', null, 'stars', 'desc', true, 50) RETURNING id
                """)
            .param("repo", publicRepoId)
            .query(Long.class)
            .single();

    assertThat(repository.parentDefinitionOrRun(false, queryId, false))
        .singleElement()
        .satisfies(row -> {
          assertThat(row.get("repository_id")).isEqualTo(publicRepoId);
          assertThat(row.get("definition")).isEqualTo(queryId);
        });
    assertThat(repository.parentDefinitionOrRun(true, watchId, false))
        .singleElement()
        .satisfies(row -> {
          assertThat(row.get("repository_id")).isEqualTo(publicRepoId);
          assertThat(row.get("definition")).isEqualTo(watchId);
        });
  }

  private long insertRepo(
      long githubId,
      String name,
      String visibility,
      boolean dashboard,
      boolean traffic,
      String verifiedAtSql) {
    return jdbc.sql(
            """
            INSERT INTO repository (
              github_id, owner_id, name, full_name, visibility, default_branch,
              stars, watchers, forks, open_issues, contributors, tracking_enabled, account_accessible,
              public_dashboard_enabled, public_traffic_enabled, public_stats_enabled,
              visibility_verified_at
            ) VALUES (
              :githubId, :ownerId, :name, :fullName, :visibility, 'main',
              1, 1, 0, 0, 1, TRUE, TRUE,
              :dashboard, :traffic, :dashboard,\
            """
                + verifiedAtSql
                + """
                ) RETURNING id
                """)
        .param("githubId", githubId)
        .param("ownerId", ownerId)
        .param("name", name)
        .param("fullName", "public-owner/" + name)
        .param("visibility", visibility)
        .param("dashboard", dashboard)
        .param("traffic", traffic)
        .query(Long.class)
        .single();
  }
}

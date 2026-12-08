package com.kholodilin.repogrowth.common.repository;

import com.kholodilin.repogrowth.common.model.northstar.NorthstarContributorDay;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarGrowthEvent;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarPathSnapshot;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarRankDay;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarReferrerSnapshot;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarRepoSpec;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarStatsDay;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarTrafficDay;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** JDBC persistence for the northstar mock seed (owners, repos, metrics, ranks, events). */
@Repository
public class NorthstarSeedRepository {

  static final String INSERT_REPOSITORY_SQL =
      """
      INSERT INTO repository (
        github_id, owner_id, name, full_name, description, visibility, default_branch,
        language, fork, archived, stars, watchers, forks, open_issues, contributors,
        tracking_enabled, account_accessible, github_created_at, github_updated_at,
        github_pushed_at, last_commit_at, enriched_at
      ) VALUES (
        :githubId, :ownerId, :name, :fullName, :description, :visibility, 'main',
        :language, FALSE, FALSE, :stars, :watchers, :forks, :openIssues, :contributors,
        FALSE, TRUE, :createdAt, :updatedAt, :pushedAt, :pushedAt, :enrichedAt
      )
      RETURNING id
      """;

  private final JdbcClient jdbc;

  public NorthstarSeedRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public long upsertOwner(long githubId, String login) {
    return jdbc.sql(
            """
            INSERT INTO github_owner (github_id, login, owner_type, avatar_url, html_url)
            VALUES (:githubId, :login, 'USER', :avatarUrl, :htmlUrl)
            ON CONFLICT (github_id) DO UPDATE SET
              login = EXCLUDED.login,
              avatar_url = EXCLUDED.avatar_url,
              html_url = EXCLUDED.html_url,
              updated_at = NOW()
            RETURNING id
            """)
        .param("githubId", githubId)
        .param("login", login)
        .param("avatarUrl", "https://avatars.githubusercontent.com/u/" + githubId + "?v=4")
        .param("htmlUrl", "https://github.com/" + login)
        .query(Long.class)
        .single();
  }

  public long upsertRepository(long ownerId, NorthstarRepoSpec spec, Instant now) {
    // Shared IT Postgres may already hold the same owner+name under a different github_id
    // (e.g. OwnerGitHubAccessIT's orbit/beacon). Adopt that row before INSERT so we do not
    // trip uq_repository_owner_name_ci while only conflicting on github_id.
    Optional<Long> byGithub =
        jdbc.sql("SELECT id FROM repository WHERE github_id = :githubId")
            .param("githubId", spec.githubId())
            .query(Long.class)
            .optional();
    Optional<Long> byOwnerName =
        jdbc.sql(
                """
                SELECT id FROM repository
                WHERE owner_id = :ownerId AND lower(name) = lower(:name)
                """)
            .param("ownerId", ownerId)
            .param("name", spec.name())
            .query(Long.class)
            .optional();
    if (byOwnerName.isPresent()
        && byGithub.isPresent()
        && !byOwnerName.get().equals(byGithub.get())) {
      // Prefer the github_id row; free the name by renaming the duplicate out of the way.
      jdbc.sql(
              """
              UPDATE repository SET
                name = :tempName,
                full_name = :tempFullName,
                updated_at = NOW()
              WHERE id = :id
              """)
          .param("tempName", spec.name() + "-seed-dup-" + byOwnerName.get())
          .param(
              "tempFullName",
              spec.ownerLogin() + "/" + spec.name() + "-seed-dup-" + byOwnerName.get())
          .param("id", byOwnerName.get())
          .update();
      byOwnerName = Optional.empty();
    }
    if (byOwnerName.isPresent() && byGithub.isEmpty()) {
      return updateRepositoryRow(byOwnerName.get(), ownerId, spec, now);
    }
    if (byGithub.isPresent()) {
      return updateRepositoryRow(byGithub.get(), ownerId, spec, now);
    }
    return bindRepositoryFields(jdbc.sql(INSERT_REPOSITORY_SQL), ownerId, spec, now)
        .param("createdAt", SqlTime.ts(Instant.parse("2024-01-15T10:00:00Z")))
        .query(Long.class)
        .single();
  }

  public void publishAndTrack(long repositoryId, boolean publishPublic, Instant verifiedAt) {
    jdbc.sql(
            """
            UPDATE repository SET
              tracking_enabled = TRUE,
              account_accessible = TRUE,
              public_dashboard_enabled = :publish,
              public_traffic_enabled = :publish,
              public_stats_enabled = :publish,
              public_search_enabled = :publish,
              public_topics_enabled = :publish,
              public_growth_events_enabled = :publish,
              visibility_verified_at = :verifiedAt,
              updated_at = NOW()
            WHERE id = :id
            """)
        .param("publish", publishPublic)
        .param("verifiedAt", SqlTime.ts(verifiedAt))
        .param("id", repositoryId)
        .update();
  }

  public void upsertTrafficDay(long repositoryId, NorthstarTrafficDay day) {
    jdbc.sql(
            """
            INSERT INTO traffic_daily (
              repository_id, traffic_date, views, unique_visitors, clones, unique_cloners
            ) VALUES (
              :repositoryId, :trafficDate, :views, :visitors, :clones, :cloners
            )
            ON CONFLICT (repository_id, traffic_date) DO UPDATE SET
              views = EXCLUDED.views,
              unique_visitors = EXCLUDED.unique_visitors,
              clones = EXCLUDED.clones,
              unique_cloners = EXCLUDED.unique_cloners,
              updated_at = NOW()
            """)
        .param("repositoryId", repositoryId)
        .param("trafficDate", day.trafficDate())
        .param("views", day.views())
        .param("visitors", day.uniqueVisitors())
        .param("clones", day.clones())
        .param("cloners", day.uniqueCloners())
        .update();
  }

  public void upsertStatsDay(long repositoryId, NorthstarStatsDay day) {
    jdbc.sql(
            """
            INSERT INTO repository_daily_stats (
              repository_id, stat_date, stars, watchers, forks, open_issues, contributors
            ) VALUES (
              :repositoryId, :statDate, :stars, :watchers, :forks, :openIssues, :contributors
            )
            ON CONFLICT (repository_id, stat_date) DO UPDATE SET
              stars = EXCLUDED.stars,
              watchers = EXCLUDED.watchers,
              forks = EXCLUDED.forks,
              open_issues = EXCLUDED.open_issues,
              contributors = EXCLUDED.contributors
            """)
        .param("repositoryId", repositoryId)
        .param("statDate", day.statDate())
        .param("stars", day.stars())
        .param("watchers", day.watchers())
        .param("forks", day.forks())
        .param("openIssues", day.openIssues())
        .param("contributors", day.contributors())
        .update();
  }

  public void replaceContributorDay(long repositoryId, NorthstarContributorDay day) {
    jdbc.sql(
            """
            UPDATE repository_daily_stats SET
              contributors = :contributors,
              contributor_logins_collected = TRUE
            WHERE repository_id = :repositoryId AND stat_date = :statDate
            """)
        .param("contributors", day.contributors())
        .param("repositoryId", repositoryId)
        .param("statDate", day.statDate())
        .update();
    jdbc.sql(
            """
            DELETE FROM repository_daily_contributor_login
            WHERE repository_id = :repositoryId AND stat_date = :statDate
            """)
        .param("repositoryId", repositoryId)
        .param("statDate", day.statDate())
        .update();
    for (String login : day.logins()) {
      jdbc.sql(
              """
              INSERT INTO repository_daily_contributor_login (repository_id, stat_date, login)
              VALUES (:repositoryId, :statDate, :login)
              """)
          .param("repositoryId", repositoryId)
          .param("statDate", day.statDate())
          .param("login", login)
          .update();
    }
  }

  public void upsertReferrerSnapshot(long repositoryId, NorthstarReferrerSnapshot snapshot) {
    jdbc.sql(
            """
            INSERT INTO traffic_referrer_snapshot (
              repository_id, snapshot_date, snapshot_at, referrer, views, unique_visitors
            ) VALUES (
              :repositoryId, :snapshotDate, :snapshotAt, :referrer, :views, :uniques
            )
            ON CONFLICT (repository_id, snapshot_date, referrer) DO UPDATE SET
              snapshot_at = EXCLUDED.snapshot_at,
              views = EXCLUDED.views,
              unique_visitors = EXCLUDED.unique_visitors
            """)
        .param("repositoryId", repositoryId)
        .param("snapshotDate", snapshot.snapshotDate())
        .param("snapshotAt", SqlTime.ts(snapshot.snapshotAt()))
        .param("referrer", snapshot.referrer())
        .param("views", snapshot.views())
        .param("uniques", snapshot.uniqueVisitors())
        .update();
  }

  public void upsertPathSnapshot(long repositoryId, NorthstarPathSnapshot snapshot) {
    jdbc.sql(
            """
            INSERT INTO traffic_path_snapshot (
              repository_id, snapshot_date, snapshot_at, path, title, views, unique_visitors, service_path
            ) VALUES (
              :repositoryId, :snapshotDate, :snapshotAt, :path, :title, :views, :uniques, :servicePath
            )
            ON CONFLICT (repository_id, snapshot_date, path) DO UPDATE SET
              snapshot_at = EXCLUDED.snapshot_at,
              title = EXCLUDED.title,
              views = EXCLUDED.views,
              unique_visitors = EXCLUDED.unique_visitors,
              service_path = EXCLUDED.service_path
            """)
        .param("repositoryId", repositoryId)
        .param("snapshotDate", snapshot.snapshotDate())
        .param("snapshotAt", SqlTime.ts(snapshot.snapshotAt()))
        .param("path", snapshot.path())
        .param("title", snapshot.title())
        .param("views", snapshot.views())
        .param("uniques", snapshot.uniqueVisitors())
        .param("servicePath", snapshot.servicePath())
        .update();
  }

  public long upsertSearchQuery(long repositoryId, String name, String query) {
    Optional<Long> existing =
        jdbc.sql(
                """
                SELECT id FROM search_query
                WHERE repository_id = :repositoryId
                  AND lower(btrim(regexp_replace(query, '\\s+', ' ', 'g'))) =
                      lower(btrim(regexp_replace(:query, '\\s+', ' ', 'g')))
                """)
            .param("repositoryId", repositoryId)
            .param("query", query)
            .query(Long.class)
            .optional();
    if (existing.isPresent()) {
      jdbc.sql(
              """
              UPDATE search_query SET
                name = :name,
                query = :query,
                enabled = TRUE,
                result_limit = 50,
                updated_at = NOW()
              WHERE id = :id
              """)
          .param("name", name)
          .param("query", query)
          .param("id", existing.get())
          .update();
      return existing.get();
    }
    return jdbc.sql(
            """
            INSERT INTO search_query (
              repository_id, name, query, enabled, result_limit
            ) VALUES (
              :repositoryId, :name, :query, TRUE, 50
            )
            RETURNING id
            """)
        .param("repositoryId", repositoryId)
        .param("name", name)
        .param("query", query)
        .query(Long.class)
        .single();
  }

  public void replaceRepositoryTopics(long repositoryId, List<String> topics) {
    jdbc.sql("DELETE FROM repository_topics WHERE repository_id = :id")
        .param("id", repositoryId)
        .update();
    for (String topic : topics) {
      jdbc.sql(
              """
              INSERT INTO repository_topics (repository_id, topic)
              VALUES (:repositoryId, :topic)
              """)
          .param("repositoryId", repositoryId)
          .param("topic", topic)
          .update();
    }
  }

  public long upsertTopicWatch(long repositoryId, String topic, String language) {
    Optional<Long> existing =
        jdbc.sql(
                """
                SELECT id FROM topic_watch
                WHERE repository_id = :repositoryId
                  AND lower(topic) = lower(:topic)
                  AND coalesce(lower(language), '') = coalesce(lower(:language), '')
                """)
            .param("repositoryId", repositoryId)
            .param("topic", topic)
            .param("language", language)
            .query(Long.class)
            .optional();
    if (existing.isPresent()) {
      jdbc.sql(
              """
              UPDATE topic_watch SET
                enabled = TRUE,
                result_limit = 50,
                updated_at = NOW()
              WHERE id = :id
              """)
          .param("id", existing.get())
          .update();
      return existing.get();
    }
    return jdbc.sql(
            """
            INSERT INTO topic_watch (repository_id, topic, language, result_limit)
            VALUES (:repositoryId, :topic, :language, 50)
            RETURNING id
            """)
        .param("repositoryId", repositoryId)
        .param("topic", topic)
        .param("language", language)
        .query(Long.class)
        .single();
  }

  public void upsertRankDay(
      long repositoryId, long definitionId, boolean topics, NorthstarRankDay day) {
    String table = topics ? "topic_run" : "search_run";
    String fk = topics ? "topic_watch_id" : "search_query_id";
    // Avoid String.formatted on a multiline SQL text block: SpotBugs flags \n in format strings.
    String sql =
        """
        INSERT INTO __TABLE__ (
          __FK__, repository_id, business_date, status,
          started_at, completed_at, snapshot_at, total_count, tracked_repository_position,
          public_scope_verified
        ) VALUES (
          :definitionId, :repositoryId, :businessDate, 'SUCCESS',
          :snapshotAt, :snapshotAt, :snapshotAt, :totalCount, :position,
          TRUE
        )
        ON CONFLICT (__FK__, business_date) DO UPDATE SET
          status = 'SUCCESS',
          started_at = EXCLUDED.started_at,
          completed_at = EXCLUDED.completed_at,
          snapshot_at = EXCLUDED.snapshot_at,
          total_count = EXCLUDED.total_count,
          tracked_repository_position = EXCLUDED.tracked_repository_position,
          public_scope_verified = TRUE,
          error_code = NULL,
          error_message = NULL,
          updated_at = NOW()
        """
            .replace("__TABLE__", table)
            .replace("__FK__", fk);
    jdbc.sql(sql)
        .param("definitionId", definitionId)
        .param("repositoryId", repositoryId)
        .param("businessDate", day.businessDate())
        .param("snapshotAt", SqlTime.ts(day.snapshotAt()))
        .param("totalCount", day.totalCount())
        .param("position", day.position())
        .update();
  }

  public void insertGrowthEvent(long repositoryId, NorthstarGrowthEvent event) {
    jdbc.sql(
            """
            INSERT INTO growth_event (
              repository_id, event_at, category, type, title, description, url, source, external_id
            ) VALUES (
              :repositoryId, :eventAt, :category, :type, :title, :description, :url, :source, :externalId
            )
            ON CONFLICT DO NOTHING
            """)
        .param("repositoryId", repositoryId)
        .param("eventAt", SqlTime.ts(event.eventAt()))
        .param("category", event.category())
        .param("type", event.type())
        .param("title", event.title())
        .param("description", event.description())
        .param("url", event.url())
        .param("source", event.source())
        .param("externalId", event.externalId())
        .update();
  }

  private long updateRepositoryRow(
      long repositoryId, long ownerId, NorthstarRepoSpec spec, Instant now) {
    bindRepositoryFields(
            jdbc.sql(
                """
                UPDATE repository SET
                  github_id = :githubId,
                  owner_id = :ownerId,
                  name = :name,
                  full_name = :fullName,
                  description = :description,
                  visibility = :visibility,
                  language = :language,
                  stars = :stars,
                  watchers = :watchers,
                  forks = :forks,
                  open_issues = :openIssues,
                  contributors = :contributors,
                  account_accessible = TRUE,
                  github_updated_at = :updatedAt,
                  github_pushed_at = :pushedAt,
                  last_commit_at = :pushedAt,
                  enriched_at = :enrichedAt,
                  updated_at = NOW()
                WHERE id = :id
                """),
            ownerId,
            spec,
            now)
        .param("id", repositoryId)
        .update();
    return repositoryId;
  }

  private JdbcClient.StatementSpec bindRepositoryFields(
      JdbcClient.StatementSpec statement, long ownerId, NorthstarRepoSpec spec, Instant now) {
    return statement
        .param("githubId", spec.githubId())
        .param("ownerId", ownerId)
        .param("name", spec.name())
        .param("fullName", spec.ownerLogin() + "/" + spec.name())
        .param(
            "description",
            "Deterministic mock repository "
                + spec.ownerLogin()
                + "/"
                + spec.name()
                + " for RGM UI regression")
        .param("visibility", spec.privateRepo() ? "PRIVATE" : "PUBLIC")
        .param("language", spec.language())
        .param("stars", spec.stars())
        .param("watchers", spec.watchers())
        .param("forks", spec.forks())
        .param("openIssues", spec.openIssues())
        .param("contributors", Math.max(1, spec.watchers() / 3))
        .param("updatedAt", SqlTime.ts(Instant.parse("2026-11-01T12:00:00Z")))
        .param("pushedAt", SqlTime.ts(Instant.parse("2026-11-01T08:00:00Z")))
        .param("enrichedAt", SqlTime.ts(now));
  }
}

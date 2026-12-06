package com.kholodilin.repogrowth.administration.repository;

import com.kholodilin.repogrowth.administration.model.PublicationModule;
import com.kholodilin.repogrowth.common.repository.SqlTime;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Persistence for publication flags, visibility verification, and public path resolution. */
@Repository
public class PublicationJdbcRepository {

  private final JdbcTemplate jdbc;

  public PublicationJdbcRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  private static String eligibleSql() {
    return "r.public_dashboard_enabled AND r.visibility='PUBLIC' AND r.visibility_verified_at<=clock_timestamp() AND r.visibility_verified_at>clock_timestamp()-(?*interval '1 millisecond')";
  }

  public Optional<Map<String, Object>> lockRepositoryPublicationRow(long repositoryId) {
    var rows =
        jdbc.query(
            "SELECT o.login,r.visibility,r.visibility_verified_at FROM repository r JOIN github_owner o ON o.id=r.owner_id WHERE r.id=? FOR UPDATE OF r",
            (rs, rowNum) -> {
              Map<String, Object> row = new LinkedHashMap<>();
              row.put("login", rs.getString("login"));
              row.put("visibility", rs.getString("visibility"));
              row.put(
                  "visibility_verified_at",
                  SqlTime.instant(rs.getTimestamp("visibility_verified_at")));
              return row;
            },
            repositoryId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public void updatePublicationFlags(
      long repositoryId,
      boolean dashboard,
      boolean traffic,
      boolean stats,
      boolean search,
      boolean topics,
      boolean growthEvents) {
    jdbc.update(
        "UPDATE repository SET public_dashboard_enabled=?,public_traffic_enabled=?,public_stats_enabled=?,public_search_enabled=?,public_topics_enabled=?,public_growth_events_enabled=? WHERE id=?",
        dashboard,
        traffic,
        stats,
        search,
        topics,
        growthEvents,
        repositoryId);
  }

  public List<String> eligibleOwnerLogins(long repositoryId, Duration verificationMaxAge) {
    return jdbc.queryForList(
        "SELECT o.login FROM repository r JOIN github_owner o ON o.id=r.owner_id WHERE r.id=? AND "
            + eligibleSql(),
        String.class,
        repositoryId,
        verificationMaxAge.toMillis());
  }

  public List<String> allowedOwnerLogins(
      long repositoryId, PublicationModule module, Duration verificationMaxAge) {
    String flag =
        switch (module) {
          case DASHBOARD -> "public_dashboard_enabled";
          case TRAFFIC -> "public_traffic_enabled";
          case STATS -> "public_stats_enabled";
          case SEARCH -> "public_search_enabled";
          case TOPICS -> "public_topics_enabled";
          case GROWTH_EVENTS -> "public_growth_events_enabled";
        };
    return jdbc.queryForList(
        "SELECT o.login FROM repository r JOIN github_owner o ON o.id=r.owner_id WHERE r.id=? AND r."
            + flag
            + " AND "
            + eligibleSql(),
        String.class,
        repositoryId,
        verificationMaxAge.toMillis());
  }

  public void updateRepositoryOwnerAndName(
      long ownerId, String name, long repositoryId, long githubId) {
    jdbc.update(
        "UPDATE repository SET owner_id=?,name=? WHERE id=? AND github_id=?",
        ownerId,
        name,
        repositoryId,
        githubId);
  }

  public boolean updateVisibilityIfFresher(
      long repositoryId, long githubId, String visibility, Instant observedAt) {
    return jdbc.update(
            "UPDATE repository SET visibility=?,visibility_verified_at=? WHERE id=? AND github_id=? AND (visibility_verified_at IS NULL OR visibility_verified_at<=?)",
            visibility,
            Timestamp.from(observedAt),
            repositoryId,
            githubId,
            Timestamp.from(observedAt))
        == 1;
  }

  public List<Map<String, Object>> findOwnersByLogin(String login) {
    return jdbc.queryForList(
        "SELECT id,login FROM github_owner WHERE lower(login)=lower(?)", login);
  }

  public List<Map<String, Object>> findOwnersByAlias(String login) {
    return jdbc.queryForList(
        "SELECT o.id,o.login FROM github_owner_alias a JOIN github_owner o ON o.id=a.owner_id WHERE lower(a.login)=lower(?)",
        login);
  }

  public long countEligibleRepositories(long ownerId, Duration verificationMaxAge) {
    Long count =
        jdbc.queryForObject(
            "SELECT count(*) FROM repository r WHERE r.owner_id=? AND " + eligibleSql(),
            Long.class,
            ownerId,
            verificationMaxAge.toMillis());
    return count == null ? 0L : count;
  }

  public List<Long> findRepositoryIdsByOwnerAndName(long ownerId, String name) {
    return jdbc.queryForList(
        "SELECT id FROM repository WHERE owner_id=? AND lower(name)=lower(?)",
        Long.class,
        ownerId,
        name);
  }

  public List<Long> findRepositoryIdsByPathAlias(String ownerLogin, String repositoryName) {
    return jdbc.queryForList(
        "SELECT repository_id FROM repository_path_alias WHERE lower(owner_login)=lower(?) AND lower(repository_name)=lower(?)",
        Long.class,
        ownerLogin,
        repositoryName);
  }

  public List<Long> findRepositoryIdsByOwnerAndAliasName(long ownerId, String repositoryName) {
    return jdbc.queryForList(
        "SELECT DISTINCT r.id FROM repository_path_alias a JOIN repository r ON r.id=a.repository_id WHERE r.owner_id=? AND lower(a.repository_name)=lower(?)",
        Long.class,
        ownerId,
        repositoryName);
  }

  public Map<String, Object> repositoryCanonicalPathParts(long repositoryId) {
    return jdbc.queryForMap(
        "SELECT r.owner_id,o.login,r.name FROM repository r JOIN github_owner o ON o.id=r.owner_id WHERE r.id=?",
        repositoryId);
  }

  public Optional<PublicationRow> publicationAdminRow(long repositoryId) {
    List<PublicationRow> rows =
        jdbc.query(
            """
            SELECT r.id,r.owner_id,'/'||o.login||'/'||r.name AS canonical_path,
              o.login,r.publication_revision,r.public_dashboard_enabled,
              r.public_traffic_enabled,r.public_stats_enabled,r.public_search_enabled,
              r.public_topics_enabled,r.public_growth_events_enabled,r.visibility,
              r.visibility_verified_at
            FROM repository r
            JOIN github_owner o ON o.id=r.owner_id
            WHERE r.id=?
            """,
            (rs, rowNum) ->
                new PublicationRow(
                    rs.getLong("id"),
                    rs.getLong("owner_id"),
                    rs.getString("canonical_path"),
                    rs.getString("login"),
                    rs.getLong("publication_revision"),
                    rs.getBoolean("public_dashboard_enabled"),
                    rs.getBoolean("public_traffic_enabled"),
                    rs.getBoolean("public_stats_enabled"),
                    rs.getBoolean("public_search_enabled"),
                    rs.getBoolean("public_topics_enabled"),
                    rs.getBoolean("public_growth_events_enabled"),
                    rs.getString("visibility"),
                    SqlTime.instant(rs.getTimestamp("visibility_verified_at"))),
            repositoryId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public void lockRepositoryId(long repositoryId) {
    jdbc.queryForList("SELECT id FROM repository WHERE id=? FOR UPDATE", repositoryId);
  }

  public void insertPublicationAudit(
      long actorId,
      String entityType,
      long entityId,
      String beforePolicyJson,
      String afterPolicyJson,
      String requestId) {
    jdbc.update(
        "INSERT INTO publication_audit(actor_id,entity_type,entity_id,before_policy,after_policy,request_id) VALUES (?,?,?,?::jsonb,?::jsonb,?)",
        actorId,
        entityType,
        entityId,
        beforePolicyJson,
        afterPolicyJson,
        requestId);
  }

  public record PublicationRow(
      long repositoryId,
      long ownerId,
      String canonicalPath,
      String ownerLogin,
      long revision,
      boolean dashboard,
      boolean traffic,
      boolean stats,
      boolean search,
      boolean topics,
      boolean growthEvents,
      String visibility,
      Instant visibilityVerifiedAt) {}
}

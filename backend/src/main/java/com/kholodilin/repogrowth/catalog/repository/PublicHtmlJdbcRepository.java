package com.kholodilin.repogrowth.catalog.repository;

import com.kholodilin.repogrowth.catalog.model.PublishedOwnerDirectoryRow;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** JDBC helpers for HTML pretty-path gating and the published owners directory. */
@RequiredArgsConstructor
@Repository
public class PublicHtmlJdbcRepository {

  private static final RowMapper<PublishedOwnerDirectoryRow> OWNER_DIRECTORY_ROW =
      (rs, rowNum) ->
          new PublishedOwnerDirectoryRow(
              rs.getLong("ownerId"),
              rs.getString("login"),
              rs.getString("type"),
              rs.getString("canonicalPath"),
              rs.getLong("repositories"),
              rs.getObject("stars", Long.class),
              rs.getObject("forks", Long.class),
              rs.getObject("watchers", Long.class),
              rs.getObject("complete", Boolean.class),
              rs.getObject("contributors", Long.class),
              rs.getObject("contributorsComplete", Boolean.class));

  private final JdbcTemplate jdbc;
  private final NamedParameterJdbcTemplate sql;

  public String gateSql() {
    return "r.public_dashboard_enabled AND r.visibility='PUBLIC' AND r.visibility_verified_at<=clock_timestamp() AND r.visibility_verified_at>clock_timestamp()-(:age*interval '1 millisecond')";
  }

  public List<Long> scopedRepositoryIds(
      long ownerId, Long repositoryId, String moduleFlag, long verificationAgeMillis) {
    Map<String, Object> p = new HashMap<>();
    p.put("age", verificationAgeMillis);
    p.put("owner", ownerId);
    p.put("repository", repositoryId);
    return sql.queryForList(
        "SELECT r.id FROM repository r WHERE r.owner_id=:owner AND (:repository::bigint IS NULL OR r.id=:repository) AND "
            + gateSql()
            + " AND r."
            + moduleFlag
            + " ORDER BY r.id",
        p,
        Long.class);
  }

  public List<Map<String, Object>> parentDefinitionOrRun(boolean topics, long id, boolean run) {
    String table =
        run ? (topics ? "topic_run" : "search_run") : topics ? "topic_watch" : "search_query";
    String join =
        run
            ? " JOIN "
                + (topics
                    ? "topic_watch q ON q.id=t.topic_watch_id"
                    : "search_query q ON q.id=t.search_query_id")
            : "";
    return jdbc.queryForList(
        "SELECT t.repository_id,"
            + (run ? "q.id" : "t.id")
            + " AS definition FROM "
            + table
            + " t"
            + join
            + " WHERE t.id=?"
            + (run ? " AND t.repository_id=q.repository_id" : ""),
        id);
  }

  public List<Map<String, Object>> topicWatchByTopic(List<Long> ids, String topic) {
    return sql.queryForList(
        "SELECT id FROM topic_watch WHERE repository_id IN (:ids) AND topic=:topic AND enabled ORDER BY id LIMIT 1",
        Map.of("ids", ids, "topic", topic));
  }

  public List<PublishedOwnerDirectoryRow> ownersDirectory(
      String column,
      String order,
      long offset,
      int limit,
      long verificationAgeMillis,
      Set<String> reserved) {
    Map<String, Object> p = new HashMap<>();
    p.put("age", verificationAgeMillis);
    p.put("reserved", reserved);
    p.put("offset", offset);
    p.put("limit", limit);
    String query =
        "WITH published AS (SELECT r.* FROM repository r JOIN github_owner o ON o.id=r.owner_id WHERE "
            + gateSql()
            +
"""
 AND lower(o.login) NOT IN (:reserved)
 AND lower(o.login) NOT LIKE 'swagger-ui%'
 AND o.login ~ '^[A-Za-z0-9][A-Za-z0-9-]{0,99}$'),
owner_totals AS (
  SELECT owner_id,count(*) AS repositories
  FROM published
  GROUP BY owner_id
),
stats_published AS (
  SELECT * FROM published WHERE public_stats_enabled
),
latest AS (
  SELECT DISTINCT ON (s.repository_id) s.*
  FROM repository_daily_stats s
  JOIN stats_published p ON p.id=s.repository_id
  WHERE s.stat_date<=CURRENT_DATE
  ORDER BY s.repository_id,s.stat_date DESC
),
totals AS (
  SELECT p.owner_id,
         count(s.repository_id)=count(*) AS complete,
         CASE WHEN count(s.repository_id)=count(*) THEN sum(s.stars) END AS stars,
         CASE WHEN count(s.repository_id)=count(*) THEN sum(s.forks) END AS forks,
         CASE WHEN count(s.repository_id)=count(*) THEN sum(s.watchers) END AS watchers
  FROM stats_published p
  LEFT JOIN latest s ON s.repository_id=p.id
  GROUP BY p.owner_id
),
contributors AS (
  SELECT p.owner_id,
         count(DISTINCT lower(btrim(c.login)))
           FILTER (WHERE c.login IS NOT NULL AND btrim(c.login)<>'') AS known,
         bool_and(
           coalesce(s.contributor_logins_collected,false)
           AND s.contributors=(
             SELECT count(*)
             FROM repository_daily_contributor_login x
             WHERE x.repository_id=s.repository_id AND x.stat_date=s.stat_date
           )
         ) AS complete
  FROM stats_published p
  LEFT JOIN latest s ON s.repository_id=p.id
  LEFT JOIN repository_daily_contributor_login c
    ON c.repository_id=s.repository_id AND c.stat_date=s.stat_date
  GROUP BY p.owner_id
)
SELECT o.id AS "ownerId",o.login,o.owner_type AS type,
       '/'||o.login AS "canonicalPath",ot.repositories,
       t.stars,t.forks,t.watchers,t.complete,
       CASE WHEN c.complete THEN c.known END AS contributors,
       c.complete AS "contributorsComplete"
FROM owner_totals ot
JOIN github_owner o ON o.id=ot.owner_id
LEFT JOIN totals t ON t.owner_id=o.id
LEFT JOIN contributors c ON c.owner_id=o.id
"""
            + " ORDER BY "
            + column
            + " "
            + order
            + " NULLS LAST,o.id LIMIT :limit OFFSET :offset";
    return sql.query(query, p, OWNER_DIRECTORY_ROW);
  }
}

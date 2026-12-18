package com.kholodilin.repogrowth.collection.repository;

import com.kholodilin.repogrowth.common.util.SqlTime;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Persistence for one public search/topic page shared by every collector process. */
@RequiredArgsConstructor
@Repository
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class SharedPublicPageJdbcRepository {
  private final JdbcTemplate jdbc;

  public void lock(String key) {
    jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, key);
  }

  public void deleteExpired(String key) {
    jdbc.update(
        """
        DELETE FROM shared_public_page
         WHERE observation_key = ?
           AND (
             (state = 'ready' AND expires_at <= clock_timestamp())
             OR (state = 'open' AND claim_until <= clock_timestamp())
           )
        """,
        key);
  }

  /**
   * @return true when this node inserted the open claim
   */
  public boolean insertClaim(String node, String key) {
    return jdbc.update(
            """
            INSERT INTO shared_public_page(observation_key, state, owner_node, claim_until)
            VALUES (?, 'open', ?, clock_timestamp() + interval '45 seconds')
            ON CONFLICT (observation_key) DO NOTHING
            """,
            key,
            node)
        == 1;
  }

  public Optional<PageRow> find(String key) {
    List<PageRow> rows =
        jdbc.query(
            """
            SELECT state,
                   owner_node,
                   payload,
                   claim_until,
                   COALESCE(claim_until > clock_timestamp(), false) AS claim_live,
                   COALESCE(expires_at > clock_timestamp(), false) AS page_live
              FROM shared_public_page
             WHERE observation_key = ?
            """,
            (rs, row) ->
                new PageRow(
                    rs.getString("state"),
                    rs.getString("owner_node"),
                    rs.getString("payload"),
                    SqlTime.instant(rs.getTimestamp("claim_until")),
                    rs.getBoolean("claim_live"),
                    rs.getBoolean("page_live")),
            key);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public boolean store(String node, String key, String payload) {
    return jdbc.update(
            """
            UPDATE shared_public_page
               SET state = 'ready',
                   payload = ?,
                   owner_node = NULL,
                   claim_until = NULL,
                   expires_at = clock_timestamp() + interval '20 minutes',
                   updated_at = clock_timestamp()
             WHERE observation_key = ?
               AND owner_node = ?
               AND state = 'open'
               AND claim_until > clock_timestamp()
            """,
            payload,
            key,
            node)
        == 1;
  }

  public void release(String node, String key) {
    jdbc.update(
        """
        DELETE FROM shared_public_page
         WHERE observation_key = ?
           AND owner_node = ?
           AND state = 'open'
        """,
        key,
        node);
  }

  public record PageRow(
      String state,
      String ownerNode,
      String payload,
      Instant claimUntil,
      boolean claimLive,
      boolean pageLive) {}
}

package com.kholodilin.repogrowth.collection.repository;

import com.kholodilin.repogrowth.collection.model.BudgetRow;
import com.kholodilin.repogrowth.collection.model.PermitRow;
import com.kholodilin.repogrowth.common.util.SqlTime;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Persistence for shared GitHub quota budget rows and request permits. */
@RequiredArgsConstructor
@Repository
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class GitHubBudgetJdbcRepository {

  private final JdbcTemplate jdbc;

  public void advisoryLock(String identity) {
    jdbc.queryForObject(
        "SELECT pg_advisory_xact_lock(hashtextextended(?,0))", Object.class, identity);
  }

  public Instant clockTimestamp() {
    return SqlTime.instant(
        jdbc.queryForObject("SELECT clock_timestamp()", java.sql.Timestamp.class));
  }

  public Optional<PermitRow> findPermit(UUID permitId) {
    var rows =
        jdbc.query(
            "SELECT permit_id,identity_key,node_key,attempt_id,resource,leased_until,ban_generation,send_started_at FROM github_request_permit WHERE permit_id=?",
            (r, n) ->
                new PermitRow(
                    r.getObject("permit_id", UUID.class),
                    r.getString("identity_key"),
                    r.getString("node_key"),
                    UUID.fromString(r.getString("attempt_id")),
                    r.getString("resource"),
                    SqlTime.instant(r.getTimestamp("leased_until")),
                    r.getLong("ban_generation"),
                    SqlTime.instant(r.getTimestamp("send_started_at"))),
            permitId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public long currentBanGeneration(String identity) {
    Long value =
        jdbc
            .query(
                "SELECT max(ban_generation) FROM github_budget WHERE identity_key=?",
                (r, n) -> r.getObject(1, Long.class),
                identity)
            .stream()
            .findFirst()
            .orElse(null);
    return value == null ? 0L : value;
  }

  public void ensureBudgetRow(
      String identity, String resource, long ceiling, Instant resetAt, Instant nextAt) {
    // A ban recorded before this resource existed still applies to the new row.
    jdbc.update(
        """
        INSERT INTO github_budget(
          identity_key, resource, remaining, reset_at, next_request_at, cooldown_until, ban_generation)
        SELECT ?, ?, ?, ?, ?,
               (SELECT max(b.cooldown_until) FROM github_budget b
                 WHERE b.identity_key = ? AND b.cooldown_until > ?),
               COALESCE((SELECT max(b.ban_generation) FROM github_budget b WHERE b.identity_key = ?), 0)
        ON CONFLICT DO NOTHING
        """,
        identity,
        resource,
        ceiling,
        SqlTime.ts(resetAt),
        SqlTime.ts(nextAt),
        identity,
        SqlTime.ts(nextAt),
        identity);
  }

  public Optional<Instant> earliestCooldown(String identity) {
    var rows =
        jdbc.query(
            "SELECT max(cooldown_until) AS cooldown_until FROM github_budget WHERE identity_key=?",
            (r, n) -> SqlTime.instant(r.getTimestamp("cooldown_until")),
            identity);
    return rows.isEmpty() || rows.getFirst() == null
        ? Optional.empty()
        : Optional.of(rows.getFirst());
  }

  /** Charges points beyond the single unit already reserved at grant time. */
  public void chargeExtra(long extra, String identity, String resource) {
    if (extra <= 0) {
      return;
    }
    jdbc.update(
        "UPDATE github_budget SET remaining=GREATEST(remaining - ?, 0) WHERE identity_key=? AND resource=?",
        extra,
        identity,
        resource);
  }

  public BudgetRow lockBudget(String identity, String resource) {
    return jdbc.queryForObject(
        "SELECT identity_key,resource,remaining,reset_at,next_request_at,cooldown_until FROM github_budget WHERE identity_key=? AND resource=? FOR UPDATE",
        (r, n) ->
            new BudgetRow(
                r.getString("identity_key"),
                r.getString("resource"),
                r.getLong("remaining"),
                SqlTime.instant(r.getTimestamp("reset_at")),
                SqlTime.instant(r.getTimestamp("next_request_at")),
                SqlTime.instant(r.getTimestamp("cooldown_until"))),
        identity,
        resource);
  }

  public Optional<Instant> activeLeaseUntil(String identity) {
    var rows =
        jdbc.query(
            "SELECT max(leased_until) AS leased_until FROM github_request_permit WHERE identity_key=? HAVING count(*)>0",
            (r, n) -> SqlTime.instant(r.getTimestamp("leased_until")),
            identity);
    return rows.isEmpty() || rows.getFirst() == null
        ? Optional.empty()
        : Optional.of(rows.getFirst());
  }

  public void deleteExpiredPermits(String identity, Instant now) {
    jdbc.update(
        "DELETE FROM github_request_permit WHERE identity_key=? AND leased_until<=?",
        identity,
        SqlTime.ts(now));
  }

  public void updateBudgetAfterGrant(
      long remaining,
      Instant resetAt,
      Instant nextRequestAt,
      Instant updatedAt,
      String identity,
      String resource) {
    jdbc.update(
        "UPDATE github_budget SET remaining=?,reset_at=?,next_request_at=?,updated_at=? WHERE identity_key=? AND resource=?",
        remaining,
        SqlTime.ts(resetAt),
        SqlTime.ts(nextRequestAt),
        SqlTime.ts(updatedAt),
        identity,
        resource);
  }

  public void insertPermit(
      UUID permitId,
      String identity,
      String node,
      UUID attemptId,
      String resource,
      Instant leasedUntil) {
    insertPermit(
        permitId, identity, node, attemptId, resource, leasedUntil, currentBanGeneration(identity));
  }

  public void insertPermit(
      UUID permitId,
      String identity,
      String node,
      UUID attemptId,
      String resource,
      Instant leasedUntil,
      long banGeneration) {
    jdbc.update(
        "INSERT INTO github_request_permit(permit_id,identity_key,node_key,attempt_id,resource,generation,leased_until,ban_generation) VALUES (?,?,?,?,?,1,?,?)",
        permitId,
        identity,
        node,
        attemptId,
        resource,
        SqlTime.ts(leasedUntil),
        banGeneration);
  }

  public List<String> permitIdentities(UUID permitId, String node) {
    return jdbc.queryForList(
        "SELECT identity_key FROM github_request_permit WHERE permit_id=? AND node_key=?",
        String.class,
        permitId,
        node);
  }

  public Optional<PermitRow> lockPermit(UUID permitId, String node) {
    var rows =
        jdbc.query(
            "SELECT permit_id,identity_key,node_key,attempt_id,resource,leased_until,ban_generation,send_started_at FROM github_request_permit WHERE permit_id=? AND node_key=? FOR UPDATE",
            (r, n) ->
                new PermitRow(
                    r.getObject("permit_id", UUID.class),
                    r.getString("identity_key"),
                    r.getString("node_key"),
                    UUID.fromString(r.getString("attempt_id")),
                    r.getString("resource"),
                    SqlTime.instant(r.getTimestamp("leased_until")),
                    r.getLong("ban_generation"),
                    SqlTime.instant(r.getTimestamp("send_started_at"))),
            permitId,
            node);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  /**
   * Atomically marks send start when the permit is still valid and no newer ban has been recorded.
   *
   * @return rows updated (1 = granted send, 0 = refused)
   */
  public int beginSend(UUID permitId, String node, Instant now) {
    return jdbc.update(
        """
        UPDATE github_request_permit p
           SET send_started_at = ?
         WHERE p.permit_id = ?
           AND p.node_key = ?
           AND p.leased_until > ?
           AND p.send_started_at IS NULL
           AND p.ban_generation = (
                 SELECT COALESCE(max(b.ban_generation), 0)
                   FROM github_budget b
                  WHERE b.identity_key = p.identity_key
               )
           AND EXISTS (
                 SELECT 1 FROM github_budget b2
                  WHERE b2.identity_key = p.identity_key
                    AND b2.resource = p.resource
                    AND b2.remaining > 0
                    AND (b2.cooldown_until IS NULL OR b2.cooldown_until <= ?)
               )
           AND (
                 p.resource <> 'search'
                 OR NOT EXISTS (
                      SELECT 1 FROM github_request_permit inflight
                       WHERE inflight.resource = 'search'
                         AND inflight.permit_id <> p.permit_id
                         AND inflight.send_started_at IS NOT NULL
                         AND inflight.leased_until > ?
                    )
               )
           AND (
                 p.resource <> 'search'
                 OR NOT EXISTS (
                      SELECT 1 FROM github_budget shared
                       WHERE shared.identity_key = 'github:shared:search'
                         AND shared.resource = 'search'
                         AND shared.cooldown_until > ?
                    )
               )
        """,
        SqlTime.ts(now),
        permitId,
        node,
        SqlTime.ts(now),
        SqlTime.ts(now),
        SqlTime.ts(now),
        SqlTime.ts(now));
  }

  public void lowerRemaining(long remaining, String identity, String resource) {
    jdbc.update(
        "UPDATE github_budget SET remaining=least(remaining,?) WHERE identity_key=? AND resource=?",
        remaining,
        identity,
        resource);
  }

  /**
   * The first future header replaces the local window estimate. Later headers only move the reset
   * forward, so an older in-flight response cannot reopen a window GitHub has already reported.
   */
  public void extendResetAt(Instant resetAt, String identity, String resource) {
    var observed = SqlTime.ts(resetAt);
    jdbc.update(
        """
        UPDATE github_budget
           SET reset_at = CASE
                 WHEN reset_observed THEN greatest(reset_at, ?)
                 WHEN ? > clock_timestamp() THEN ?
                 ELSE greatest(reset_at, ?)
               END,
               reset_observed = reset_observed OR (? > clock_timestamp())
         WHERE identity_key = ? AND resource = ?
        """,
        observed,
        observed,
        observed,
        observed,
        observed,
        identity,
        resource);
  }

  /** A rolled window is a local estimate again until the next GitHub header. */
  public void markResetEstimated(String identity, String resource) {
    jdbc.update(
        "UPDATE github_budget SET reset_observed=false WHERE identity_key=? AND resource=?",
        identity,
        resource);
  }

  public void extendCooldown(Instant cooldown, String identity) {
    jdbc.update(
        """
        UPDATE github_budget
           SET cooldown_until = greatest(cooldown_until, ?),
               ban_generation = ban_generation + 1
         WHERE identity_key = ?
        """,
        SqlTime.ts(cooldown),
        identity);
  }

  /**
   * Search-quota pauses stay on the search row. They must not freeze core or GraphQL, and they must
   * not bump the shared ban generation that voids in-flight permits for other resources.
   */
  public void extendResourceCooldown(Instant cooldown, String identity, String resource) {
    jdbc.update(
        """
        UPDATE github_budget
           SET cooldown_until = greatest(cooldown_until, ?)
         WHERE identity_key = ? AND resource = ?
        """,
        SqlTime.ts(cooldown),
        identity,
        resource);
  }

  /**
   * @return {@code true} when this call inserted the receipt (first reporter).
   */
  public boolean insertReceipt(UUID permitId) {
    return jdbc.update(
            "INSERT INTO github_budget_receipt(permit_id) VALUES (?) ON CONFLICT DO NOTHING",
            permitId)
        == 1;
  }

  public void deletePermit(UUID permitId) {
    jdbc.update("DELETE FROM github_request_permit WHERE permit_id=?", permitId);
  }

  public List<Map<String, Object>> listBudgets() {
    return jdbc.queryForList(
        "SELECT identity_key,resource,remaining,reset_at,next_request_at,cooldown_until FROM github_budget ORDER BY identity_key,resource");
  }
}

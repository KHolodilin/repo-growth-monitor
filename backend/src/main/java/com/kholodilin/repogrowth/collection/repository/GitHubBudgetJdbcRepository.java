package com.kholodilin.repogrowth.collection.repository;

import com.kholodilin.repogrowth.collection.model.BudgetRow;
import com.kholodilin.repogrowth.collection.model.PermitRow;
import com.kholodilin.repogrowth.common.repository.SqlTime;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Persistence for shared GitHub quota budget rows and request permits. */
@Repository
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class GitHubBudgetJdbcRepository {

  private final JdbcTemplate jdbc;

  public GitHubBudgetJdbcRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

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
            "SELECT permit_id,identity_key,node_key,attempt_id,resource,leased_until FROM github_request_permit WHERE permit_id=?",
            (r, n) ->
                new PermitRow(
                    r.getObject("permit_id", UUID.class),
                    r.getString("identity_key"),
                    r.getString("node_key"),
                    UUID.fromString(r.getString("attempt_id")),
                    r.getString("resource"),
                    SqlTime.instant(r.getTimestamp("leased_until"))),
            permitId);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public void ensureBudgetRow(
      String identity, String resource, long ceiling, Instant resetAt, Instant nextAt) {
    jdbc.update(
        "INSERT INTO github_budget(identity_key,resource,remaining,reset_at,next_request_at) VALUES (?,?,?, ?,?) ON CONFLICT DO NOTHING",
        identity,
        resource,
        ceiling,
        SqlTime.ts(resetAt),
        SqlTime.ts(nextAt));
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
            "SELECT max(leased_until) AS leased_until FROM github_request_permit WHERE (identity_key=? OR ?='github:unclassified') HAVING count(*)>0",
            (r, n) -> SqlTime.instant(r.getTimestamp("leased_until")),
            identity,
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
    jdbc.update(
        "INSERT INTO github_request_permit(permit_id,identity_key,node_key,attempt_id,resource,generation,leased_until) VALUES (?,?,?,?,?,1,?)",
        permitId,
        identity,
        node,
        attemptId,
        resource,
        SqlTime.ts(leasedUntil));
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
            "SELECT permit_id,identity_key,node_key,attempt_id,resource,leased_until FROM github_request_permit WHERE permit_id=? AND node_key=? FOR UPDATE",
            (r, n) ->
                new PermitRow(
                    r.getObject("permit_id", UUID.class),
                    r.getString("identity_key"),
                    r.getString("node_key"),
                    UUID.fromString(r.getString("attempt_id")),
                    r.getString("resource"),
                    SqlTime.instant(r.getTimestamp("leased_until"))),
            permitId,
            node);
    return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
  }

  public void lowerRemaining(long remaining, String identity, String resource) {
    jdbc.update(
        "UPDATE github_budget SET remaining=least(remaining,?) WHERE identity_key=? AND resource=?",
        remaining,
        identity,
        resource);
  }

  public void extendResetAt(Instant resetAt, String identity, String resource) {
    jdbc.update(
        "UPDATE github_budget SET reset_at=greatest(reset_at,?) WHERE identity_key=? AND resource=?",
        SqlTime.ts(resetAt),
        identity,
        resource);
  }

  public void extendCooldown(Instant cooldown, String identity) {
    jdbc.update(
        "UPDATE github_budget SET cooldown_until=greatest(cooldown_until,?) WHERE identity_key=?",
        SqlTime.ts(cooldown),
        identity);
  }

  public void insertReceipt(UUID permitId) {
    jdbc.update(
        "INSERT INTO github_budget_receipt(permit_id) VALUES (?) ON CONFLICT DO NOTHING", permitId);
  }

  public void deletePermit(UUID permitId) {
    jdbc.update("DELETE FROM github_request_permit WHERE permit_id=?", permitId);
  }

  public List<Map<String, Object>> listBudgets() {
    return jdbc.queryForList(
        "SELECT identity_key,resource,remaining,reset_at,next_request_at,cooldown_until FROM github_budget ORDER BY identity_key,resource");
  }
}

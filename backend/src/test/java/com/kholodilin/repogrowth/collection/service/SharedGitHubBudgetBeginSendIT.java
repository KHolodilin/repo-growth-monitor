package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * IT15/IT19 (partial): real PostgreSQL beginSend barrier — a newer ban generation blocks send
 * before transport; a matching permit is granted once.
 */
@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.credentials.enabled=true",
      "rgm.credentials.active-key-id=test",
      "rgm.credentials.encryption-keys.test=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
      "rgm.orchestration.nodes[0].key=collector-it-1",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://collector-it-1.example",
      "rgm.orchestration.nodes[0].enabled=true",
      "rgm.orchestration.nodes[0].resolve-token=test-resolve-token-0123456789abcdef"
    })
class SharedGitHubBudgetBeginSendIT extends AbstractPostgresTest {
  private static final String IDENTITY = "github:user:begin-send-it";
  private static final String NODE = "collector-it-1";

  @Autowired private GitHubBudgetJdbcRepository budgets;
  @Autowired private SharedGitHubBudget shared;
  @Autowired private JdbcTemplate jdbc;

  @BeforeEach
  void cleanBudgetTables() {
    jdbc.update("DELETE FROM github_budget_receipt");
    jdbc.update("DELETE FROM github_request_permit");
    jdbc.update("DELETE FROM github_budget WHERE identity_key = ?", IDENTITY);
  }

  @Test
  void beginSendGrantedThenRefusedAfterBanBump() {
    Instant lease = Instant.now().plusSeconds(300);
    Instant reset = Instant.now().plusSeconds(3600);
    jdbc.update(
        """
        INSERT INTO github_budget(
          identity_key, resource, remaining, reset_at, next_request_at, cooldown_until, ban_generation)
        VALUES (?, 'core', 100, ?, ?, NULL, 0)
        """,
        IDENTITY,
        java.sql.Timestamp.from(reset),
        java.sql.Timestamp.from(Instant.now()));
    UUID permit = UUID.randomUUID();
    budgets.insertPermit(permit, IDENTITY, NODE, UUID.randomUUID(), "core", lease, 0L);

    assertThat(shared.beginSend(NODE, permit)).isTrue();
    // Idempotent second beginSend on same permit must not grant again.
    assertThat(budgets.beginSend(permit, NODE, Instant.now())).isEqualTo(0);

    budgets.deletePermit(permit);
    budgets.extendCooldown(Instant.now().plusSeconds(90), IDENTITY);
    UUID second = UUID.randomUUID();
    // Stale ban_generation on the permit vs bumped budget row.
    budgets.insertPermit(second, IDENTITY, NODE, UUID.randomUUID(), "core", lease, 0L);
    assertThat(shared.beginSend(NODE, second)).isFalse();
  }

  @Test
  void oneInFlightSearchPausesEveryIdentityUntilTheReset() {
    Instant lease = Instant.now().plusSeconds(300);
    Instant reset = Instant.now().plusSeconds(180);
    insertSearchBudget(IDENTITY, 100, reset);
    insertSearchBudget("github:user:search-other", 100, reset);
    insertSearchBudget("github:user:search-core", 100, reset);
    jdbc.update(
        """
        INSERT INTO github_budget(
          identity_key, resource, remaining, reset_at, next_request_at, cooldown_until, ban_generation)
        VALUES ('github:user:search-core', 'core', 100, ?, ?, NULL, 0)
        """,
        java.sql.Timestamp.from(reset),
        java.sql.Timestamp.from(Instant.now()));
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();
    budgets.insertPermit(first, IDENTITY, NODE, UUID.randomUUID(), "search", lease, 0L);
    budgets.insertPermit(
        second, "github:user:search-other", NODE, UUID.randomUUID(), "search", lease, 0L);

    assertThat(shared.beginSend(NODE, first)).isTrue();
    assertThat(shared.beginSend(NODE, second)).isFalse();
    Integer parked =
        jdbc.queryForObject(
            "SELECT count(*) FROM github_request_permit WHERE permit_id = ?",
            Integer.class,
            second);
    assertThat(parked).isZero();

    assertThat(shared.report(NODE, new SharedGitHubBudget.Report(first, 403, 0L, reset, null)))
        .isTrue();
    UUID third = UUID.randomUUID();
    budgets.insertPermit(
        third, "github:user:search-other", NODE, UUID.randomUUID(), "search", lease, 0L);
    assertThat(shared.beginSend(NODE, third)).isFalse();

    UUID core = UUID.randomUUID();
    budgets.insertPermit(
        core, "github:user:search-core", NODE, UUID.randomUUID(), "core", lease, 0L);
    assertThat(shared.beginSend(NODE, core)).isTrue();
  }

  private void insertSearchBudget(String identity, int remaining, Instant reset) {
    jdbc.update("DELETE FROM github_budget WHERE identity_key = ?", identity);
    jdbc.update(
        """
        INSERT INTO github_budget(
          identity_key, resource, remaining, reset_at, next_request_at, cooldown_until, ban_generation)
        VALUES (?, 'search', ?, ?, ?, NULL, 0)
        """,
        identity,
        remaining,
        java.sql.Timestamp.from(reset),
        java.sql.Timestamp.from(Instant.now()));
  }
}

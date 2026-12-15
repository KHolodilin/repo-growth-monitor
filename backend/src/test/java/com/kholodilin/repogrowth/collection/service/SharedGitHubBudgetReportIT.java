package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository;
import com.kholodilin.repogrowth.collection.service.SharedGitHubBudget.Report;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** IT19/IT20-shaped: duplicate reports on PostgreSQL do not double-charge the shared budget. */
@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.credentials.enabled=true",
      "rgm.credentials.active-key-id=test",
      "rgm.credentials.encryption-keys.test=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
      "rgm.orchestration.nodes[0].key=node-report",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://node-report.example",
      "rgm.orchestration.nodes[0].enabled=true",
      "rgm.orchestration.nodes[0].resolve-token=test-resolve-token-012345678901234567"
    })
class SharedGitHubBudgetReportIT extends AbstractPostgresTest {
  private static final String IDENTITY = "github:user:report-it";
  private static final String NODE = "node-report";

  @Autowired SharedGitHubBudget budget;
  @Autowired GitHubBudgetJdbcRepository budgets;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void clean() {
    jdbc.update("DELETE FROM github_budget_receipt");
    jdbc.update("DELETE FROM github_request_permit");
    jdbc.update("DELETE FROM github_budget WHERE identity_key = ?", IDENTITY);
  }

  @Test
  void duplicateReportIsIdempotent() {
    Instant lease = Instant.now().plusSeconds(120);
    Instant reset = Instant.now().plusSeconds(3600);
    jdbc.update(
        """
        INSERT INTO github_budget(
          identity_key, resource, remaining, reset_at, next_request_at, cooldown_until, ban_generation)
        VALUES (?, 'core', 50, ?, ?, NULL, 0)
        """,
        IDENTITY,
        java.sql.Timestamp.from(reset),
        java.sql.Timestamp.from(Instant.now()));
    UUID permit = UUID.randomUUID();
    budgets.insertPermit(permit, IDENTITY, NODE, UUID.randomUUID(), "core", lease, 0L);

    Report body = new Report(permit, 200, 40L, reset, null);
    assertThat(budget.report(NODE, body)).isTrue();
    long remainingAfterFirst =
        jdbc.queryForObject(
            "SELECT remaining FROM github_budget WHERE identity_key=? AND resource='core'",
            Long.class,
            IDENTITY);
    assertThat(remainingAfterFirst).isEqualTo(40L);

    assertThat(budget.report(NODE, body)).isFalse();
    assertThat(
            jdbc.queryForObject(
                "SELECT remaining FROM github_budget WHERE identity_key=? AND resource='core'",
                Long.class,
                IDENTITY))
        .isEqualTo(40L);
  }
}
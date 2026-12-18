package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository;
import com.kholodilin.repogrowth.collection.service.SharedGitHubBudget.Report;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.sql.Timestamp;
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
      "rgm.orchestration.nodes[0].key=collector-it-1",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://collector-it-1.example",
      "rgm.orchestration.nodes[0].enabled=true",
      "rgm.orchestration.nodes[0].resolve-token=test-resolve-token-0123456789abcdef"
    })
class SharedGitHubBudgetReportIT extends AbstractPostgresTest {
  private static final String IDENTITY = "github:user:report-it";
  private static final String NODE = "collector-it-1";

  @Autowired SharedGitHubBudget budget;
  @Autowired GitHubBudgetJdbcRepository budgets;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void clean() {
    jdbc.update("DELETE FROM github_budget_receipt");
    jdbc.update("DELETE FROM github_request_permit");
    jdbc.update("DELETE FROM github_budget WHERE identity_key=?", IDENTITY);
    jdbc.update(
        "INSERT INTO github_budget(identity_key,resource,remaining,reset_at,next_request_at) VALUES (?,?,50,now()+interval '1 hour',now())",
        IDENTITY,
        "core");
  }

  @Test
  void duplicateReportDoesNotRestoreRemaining() {
    UUID permit = UUID.randomUUID();
    UUID attempt = UUID.randomUUID();
    Instant leased = Instant.now().plusSeconds(60);
    budgets.insertPermit(permit, IDENTITY, NODE, attempt, "core", leased);
    assertThat(
            budget.report(
                NODE, new Report(permit, 200, 40L, Instant.now().plusSeconds(3600), null)))
        .isTrue();
    Long remaining =
        jdbc.queryForObject(
            "SELECT remaining FROM github_budget WHERE identity_key=? AND resource='core'",
            Long.class,
            IDENTITY);
    assertThat(remaining).isEqualTo(40L);
    assertThat(budget.report(NODE, new Report(permit, 200, 99L, null, null))).isFalse();
    assertThat(
            jdbc.queryForObject(
                "SELECT remaining FROM github_budget WHERE identity_key=? AND resource='core'",
                Long.class,
                IDENTITY))
        .isEqualTo(40L);
  }

  @Test
  void firstFutureHeaderReplacesTheLocalEstimateAndLaterOnesOnlyExtend() {
    Instant observed = Instant.now().plusSeconds(180);
    reportReset(observed);
    assertThat(storedReset()).isBetween(observed.minusSeconds(2), observed.plusSeconds(2));
    assertThat(resetObserved()).isTrue();

    Instant earlier = Instant.now().plusSeconds(30);
    reportReset(earlier);
    assertThat(storedReset()).isAfter(earlier.plusSeconds(60));

    Instant later = Instant.now().plusSeconds(400);
    reportReset(later);
    assertThat(storedReset()).isBetween(later.minusSeconds(2), later.plusSeconds(2));
  }

  private void reportReset(Instant resetAt) {
    UUID permit = UUID.randomUUID();
    budgets.insertPermit(
        permit, IDENTITY, NODE, UUID.randomUUID(), "core", Instant.now().plusSeconds(60));
    assertThat(budget.report(NODE, new Report(permit, 200, 40L, resetAt, null))).isTrue();
  }

  private Instant storedReset() {
    Timestamp stored =
        jdbc.queryForObject(
            "SELECT reset_at FROM github_budget WHERE identity_key=? AND resource='core'",
            Timestamp.class,
            IDENTITY);
    return stored.toInstant();
  }

  private boolean resetObserved() {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT reset_observed FROM github_budget WHERE identity_key=? AND resource='core'",
            Boolean.class,
            IDENTITY));
  }
}

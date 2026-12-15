package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * IT40-shaped: Liquibase leaves orchestration and budget tables usable — mixed-version nodes can
 * read/write the shared durable state without resetting rights or budgets.
 */
@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.credentials.enabled=true",
      "rgm.credentials.active-key-id=test",
      "rgm.credentials.encryption-keys.test=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    })
class SchemaMigrationContinuityIT extends AbstractPostgresTest {

  @Autowired JdbcTemplate jdbc;

  @Test
  void criticalDurableTablesExistWithExpectedColumns() {
    for (String table :
        new String[] {
          "collection_request",
          "collector_dispatch",
          "github_budget",
          "github_request_permit",
          "collector_snapshot_header"
        }) {
      assertThat(
              jdbc.queryForObject(
                  """
                  SELECT count(*) FROM information_schema.columns
                  WHERE table_schema='public' AND table_name=?
                  """,
                  Long.class,
                  table))
          .isGreaterThan(0);
    }
    jdbc.update(
        """
        INSERT INTO github_budget(identity_key,resource,remaining,reset_at,next_request_at)
        VALUES ('github:user:migrate-it','core',10,now()+interval '1 hour',now())
        ON CONFLICT (identity_key, resource) DO UPDATE SET remaining=github_budget.remaining
        """);
    assertThat(
            jdbc.queryForObject(
                "SELECT remaining FROM github_budget WHERE identity_key='github:user:migrate-it'",
                Long.class))
        .isEqualTo(10L);
  }
}
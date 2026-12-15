package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * IT02-shaped: application boots against PostgreSQL after Liquibase; SQL responds and schema
 * history is present (no crash loop / empty catalog).
 */
@SpringBootTest
class PostgresDbReadinessIT extends AbstractPostgresTest {

  @Autowired DataSource dataSource;
  @Autowired JdbcTemplate jdbc;

  @Test
  void datasourceAnswersAndMigrationsApplied() {
    assertThat(dataSource).isNotNull();
    assertThat(jdbc.queryForObject("SELECT 1", Integer.class)).isEqualTo(1);
    Long changes =
        jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long.class);
    assertThat(changes).isPositive();
    assertThat(
            jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema='public' AND table_name='collection_request'",
                String.class))
        .contains("collection_request");
  }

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
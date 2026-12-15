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
}
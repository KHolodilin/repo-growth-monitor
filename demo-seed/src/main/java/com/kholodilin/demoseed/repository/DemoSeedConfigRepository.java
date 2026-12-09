package com.kholodilin.demoseed.repository;

import java.sql.Connection;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.stereotype.Repository;

/**
 * Inserts the bound {@code demo_seed_config} row (table DDL comes from bootstrap scripts).
 */
@Repository
public class DemoSeedConfigRepository {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedConfigRepository.class);

  private static final String INSERT_CONFIG =
      """
      INSERT INTO demo_seed_config (
        preset, seed, user_count, owner_count, repository_count, history_days, base_date
      ) VALUES (
        :preset, :seed, :userCount, :ownerCount, :repositoryCount, :historyDays, :baseDate
      )
      """;

  void insertConfig(
      Connection connection,
      String preset,
      long seed,
      Integer userCount,
      Integer ownerCount,
      Integer repositoryCount,
      int historyDays,
      LocalDate baseDate) {
    MapSqlParameterSource params =
        new MapSqlParameterSource()
            .addValue("preset", preset)
            .addValue("seed", seed)
            .addValue("userCount", userCount)
            .addValue("ownerCount", ownerCount)
            .addValue("repositoryCount", repositoryCount)
            .addValue("historyDays", historyDays)
            .addValue("baseDate", baseDate);
    try {
      SingleConnectionDataSource single = new SingleConnectionDataSource(connection, true);
      NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(single);
      named.update(INSERT_CONFIG, params);
    } catch (RuntimeException ex) {
      log.error("demo_seed_config insert failed", ex);
      throw ex;
    }
  }
}

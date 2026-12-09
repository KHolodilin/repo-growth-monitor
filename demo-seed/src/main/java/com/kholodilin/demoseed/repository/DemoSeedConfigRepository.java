package com.kholodilin.demoseed.repository;

import com.kholodilin.demoseed.model.DemoSeedSettings;
import java.util.Objects;
import javax.sql.DataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inserts the bound {@code demo_seed_config} row (table DDL comes from bootstrap scripts). Uses the
 * Spring-managed transaction DataSource when a transaction is active.
 */
@Slf4j
@Repository
public class DemoSeedConfigRepository {

  private static final String INSERT_CONFIG =
      """
      INSERT INTO demo_seed_config (
        preset, seed, user_count, owner_count, repository_count, history_days, base_date
      ) VALUES (
        :preset, :seed, :userCount, :ownerCount, :repositoryCount, :historyDays, :baseDate
      )
      """;

  private final NamedParameterJdbcTemplate jdbc;

  public DemoSeedConfigRepository(DataSource dataSource) {
    this.jdbc = new NamedParameterJdbcTemplate(Objects.requireNonNull(dataSource, "dataSource"));
  }

  @Transactional(rollbackFor = Exception.class)
  public void insertConfig(DemoSeedSettings settings) {
    Objects.requireNonNull(settings, "settings");
    MapSqlParameterSource params =
        new MapSqlParameterSource()
            .addValue("preset", settings.preset())
            .addValue("seed", settings.seed())
            .addValue("userCount", settings.userCount())
            .addValue("ownerCount", settings.ownerCount())
            .addValue("repositoryCount", settings.repositoryCount())
            .addValue("historyDays", settings.historyDays())
            .addValue("baseDate", settings.baseDate());
    try {
      jdbc.update(INSERT_CONFIG, params);
    } catch (RuntimeException ex) {
      log.error("demo_seed_config insert failed", ex);
      throw ex;
    }
  }
}

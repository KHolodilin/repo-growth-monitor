package com.kholodilin.demoseed.repository;

import com.kholodilin.demoseed.model.DemoSeedSettings;
import java.util.Objects;
import javax.sql.DataSource;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Inserts seed parameters into {@code demo_seed_config} via {@link NamedParameterJdbcTemplate}
 * (table DDL comes from bootstrap scripts). A single INSERT needs no {@code @Transactional}.
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class DemoSeedParameterInserter {

  private static final String INSERT_CONFIG =
      """
      INSERT INTO demo_seed_config (
        preset, seed, user_count, owner_count, repository_count, history_days, base_date
      ) VALUES (
        :preset, :seed, :userCount, :ownerCount, :repositoryCount, :historyDays, :baseDate
      )
      """;

  @NonNull private final NamedParameterJdbcTemplate jdbc;

  /** Boot / tests can pass {@link DataSource}; wraps into {@link NamedParameterJdbcTemplate}. */
  @Autowired
  public DemoSeedParameterInserter(DataSource dataSource) {
    this(new NamedParameterJdbcTemplate(Objects.requireNonNull(dataSource, "dataSource")));
  }

  /** Binds {@link DemoSeedSettings} into one {@code demo_seed_config} row. */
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

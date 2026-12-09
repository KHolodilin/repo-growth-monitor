package com.kholodilin.demoseed.service;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.repository.DemoSeedJdbcRepository;
import com.kholodilin.demoseed.repository.DemoSeedTx;
import com.kholodilin.demoseed.repository.DemoSqlScriptRepository;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

/** Orchestrates schema wait then demo SQL fixtures; repositories own JDBC resources. */
public class DemoSeedService {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedService.class);

  /** DDL for {@code demo_seed_config}; applied before the bound-parameter insert. */
  public static final String CONFIG_SCHEMA_SCRIPT = "00-config-schema.sql";

  private final DemoSqlScriptRepository scripts;
  private final DemoSeedJdbcRepository jdbc;

  public DemoSeedService(DemoSqlScriptRepository scripts, DemoSeedJdbcRepository jdbc) {
    this.scripts = scripts;
    this.jdbc = jdbc;
  }

  /** Full oneshot: optional schema wait, load fixtures, log catalog counts. */
  public void run(DemoSeedSettings settings) throws Exception {
    log.info(
        "demo-seed: preset={} seed={} history={} base={}",
        settings.preset(),
        settings.seed(),
        settings.historyDays(),
        settings.baseDate());
    if (settings.schemaWaitSeconds() > 0) {
      waitForProductSchema(Duration.ofSeconds(settings.schemaWaitSeconds()));
    }
    load(settings);
    SeedCounts counts = count();
    log.info(
        "demo-seed: done owners={} repos={} mock_logins={}",
        counts.owners(),
        counts.repositories(),
        counts.mockLogins());
  }

  /** Schema readiness lives in {@link DemoSeedJdbcRepository}; service only delegates. */
  public void waitForProductSchema(Duration timeout) throws Exception {
    jdbc.waitForProductSchema(timeout);
  }

  public void load(DemoSeedSettings settings) throws Exception {
    jdbc.inTransaction(
        tx -> {
          applyConfig(tx, settings);
          for (String file : scripts.listSqlScripts()) {
            if (CONFIG_SCHEMA_SCRIPT.equals(file)) {
              continue;
            }
            tx.executeScript(file);
          }
        });
  }

  /** Loads only {@code 05-users.sql} (mock login catalog) for focused ITs. */
  public void loadUsersOnly(DemoSeedSettings settings) throws Exception {
    jdbc.inTransaction(
        tx -> {
          applyConfig(tx, settings);
          tx.executeScript("05-users.sql");
        });
  }

  public SeedCounts count() throws Exception {
    DemoSeedJdbcRepository.SeedCounts counted = jdbc.count();
    return new SeedCounts(counted.owners(), counted.repositories(), counted.mockLogins());
  }

  public record SeedCounts(long owners, long repositories, long mockLogins) {}

  private void applyConfig(DemoSeedTx tx, DemoSeedSettings settings) throws Exception {
    tx.executeScript(CONFIG_SCHEMA_SCRIPT);
    tx.insertConfig(configParams(settings));
  }

  static MapSqlParameterSource configParams(DemoSeedSettings settings) {
    return new MapSqlParameterSource()
        .addValue("preset", settings.preset())
        .addValue("seed", settings.seed())
        .addValue("userCount", settings.userCount())
        .addValue("ownerCount", settings.ownerCount())
        .addValue("repositoryCount", settings.repositoryCount())
        .addValue("historyDays", settings.historyDays())
        .addValue("baseDate", settings.baseDate());
  }
}

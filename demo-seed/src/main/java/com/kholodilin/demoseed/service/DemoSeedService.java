package com.kholodilin.demoseed.service;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.repository.DemoSeedJdbcRepository;
import com.kholodilin.demoseed.repository.DemoSeedTx;
import com.kholodilin.demoseed.repository.DemoSqlScriptCatalog;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Orchestrates schema wait then demo SQL fixtures; repositories own JDBC resources. */
@Service
public class DemoSeedService {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedService.class);

  private final DemoSqlScriptCatalog catalog;
  private final DemoSeedJdbcRepository jdbc;

  public DemoSeedService(DemoSqlScriptCatalog catalog, DemoSeedJdbcRepository jdbc) {
    this.catalog = catalog;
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

  /**
   * Applies every discovered {@code *.sql} in catalog filename order. After the first script (config
   * DDL), inserts the bound {@code demo_seed_config} row so later scripts can read it.
   */
  public void load(DemoSeedSettings settings) throws Exception {
    jdbc.inTransaction(tx -> {
      List<String> files = catalog.listSqlScripts();
      boolean configInserted = false;
      for (String file : files) {
        tx.executeScript(file);
        if (!configInserted) {
          insertConfig(tx, settings);
          configInserted = true;
        }
      }
    });
  }

  public SeedCounts count() throws Exception {
    DemoSeedJdbcRepository.SeedCounts counted = jdbc.count();
    return new SeedCounts(counted.owners(), counted.repositories(), counted.mockLogins());
  }

  public record SeedCounts(long owners, long repositories, long mockLogins) {}

  private static void insertConfig(DemoSeedTx tx, DemoSeedSettings settings) {
    tx.insertConfig(
        settings.preset(),
        settings.seed(),
        settings.userCount(),
        settings.ownerCount(),
        settings.repositoryCount(),
        settings.historyDays(),
        settings.baseDate());
  }
}

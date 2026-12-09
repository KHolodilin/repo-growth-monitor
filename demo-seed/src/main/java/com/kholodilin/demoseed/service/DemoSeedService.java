package com.kholodilin.demoseed.service;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.repository.DemoSeedCountRepository;
import com.kholodilin.demoseed.repository.DemoSeedSchemaRepository;
import com.kholodilin.demoseed.repository.DemoSeedTransactions;
import com.kholodilin.demoseed.repository.DemoSeedTx;
import com.kholodilin.demoseed.repository.DemoSqlScriptCatalog;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Orchestrates schema wait then demo SQL fixtures; repositories own JDBC resources. */
@Service
public class DemoSeedService {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedService.class);

  private final DemoSqlScriptCatalog catalog;
  private final DemoSeedSchemaRepository schema;
  private final DemoSeedTransactions transactions;
  private final DemoSeedCountRepository counts;

  public DemoSeedService(
      DemoSqlScriptCatalog catalog,
      DemoSeedSchemaRepository schema,
      DemoSeedTransactions transactions,
      DemoSeedCountRepository counts) {
    this.catalog = catalog;
    this.schema = schema;
    this.transactions = transactions;
    this.counts = counts;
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
    SeedCounts counted = count();
    log.info(
        "demo-seed: done owners={} repos={} mock_logins={}",
        counted.owners(),
        counted.repositories(),
        counted.mockLogins());
  }

  /** Schema readiness lives in {@link DemoSeedSchemaRepository}; service only delegates. */
  public void waitForProductSchema(Duration timeout) throws Exception {
    schema.waitForProductSchema(timeout);
  }

  /**
   * Applies bootstrap {@code *.sql}, then bound {@code demo_seed_config} insert, then fixtures
   * {@code *.sql} — each catalog in filename order.
   */
  public void load(DemoSeedSettings settings) throws Exception {
    transactions.inTransaction(tx -> {
      for (String file : catalog.listBootstrapScripts()) {
        tx.executeBootstrapScript(file);
      }
      insertConfig(tx, settings);
      for (String file : catalog.listFixtureScripts()) {
        tx.executeFixtureScript(file);
      }
    });
  }

  public SeedCounts count() throws Exception {
    DemoSeedCountRepository.SeedCounts counted = counts.count();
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

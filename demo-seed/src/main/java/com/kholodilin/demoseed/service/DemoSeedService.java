package com.kholodilin.demoseed.service;

import com.kholodilin.demoseed.model.DemoSeedSettings;
import com.kholodilin.demoseed.model.SeedCounts;
import com.kholodilin.demoseed.repository.DemoSeedConfigRepository;
import com.kholodilin.demoseed.repository.DemoSeedCountRepository;
import com.kholodilin.demoseed.repository.DemoSeedSchemaRepository;
import com.kholodilin.demoseed.repository.DemoSqlScriptCatalog;
import com.kholodilin.demoseed.repository.DemoSqlScriptExecutor;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Oneshot orchestrator: {@link #run} is the only public API. Schema wait (optional), then each
 * bootstrap script, {@code insertConfig}, and each fixture script in its own Spring transaction,
 * then catalog counts. Repositories own JDBC resources.
 */
@Service
public class DemoSeedService {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedService.class);

  private final DemoSqlScriptCatalog catalog;
  private final DemoSeedSchemaRepository schema;
  private final DemoSqlScriptExecutor scripts;
  private final DemoSeedConfigRepository config;
  private final DemoSeedCountRepository counts;
  private final TransactionTemplate tx;

  public DemoSeedService(
      DemoSqlScriptCatalog catalog,
      DemoSeedSchemaRepository schema,
      DemoSqlScriptExecutor scripts,
      DemoSeedConfigRepository config,
      DemoSeedCountRepository counts,
      PlatformTransactionManager transactionManager) {
    this.catalog = catalog;
    this.schema = schema;
    this.scripts = scripts;
    this.config = config;
    this.counts = counts;
    this.tx = new TransactionTemplate(transactionManager);
  }

  /**
   * Full oneshot pipeline. Never swallows failures — each step logs ERROR then rethrows. Each SQL
   * script and the config insert commits in its own transaction.
   */
  public void run(DemoSeedSettings settings) throws Exception {
    log.info("demo-seed: start {}", settings);

    if (settings.schemaWaitSeconds() > 0) {
      Duration timeout = Duration.ofSeconds(settings.schemaWaitSeconds());
      log.info("demo-seed: wait schema start timeout={}", timeout);
      try {
        schema.waitForProductSchema(timeout);
        log.info("demo-seed: wait schema finish");
      } catch (Exception ex) {
        log.error("demo-seed: wait schema failed", ex);
        throw ex;
      }
    }

    for (String file : catalog.listBootstrapScripts()) {
      log.info("demo-seed: script start (bootstrap) {}", file);
      try {
        inTransaction(() -> scripts.executeBootstrapScript(file));
        log.info("demo-seed: script finish (bootstrap) {}", file);
      } catch (Exception ex) {
        log.error("demo-seed: script failed (bootstrap) {}", file, ex);
        throw ex;
      }
    }

    log.info("demo-seed: insertConfig start {}", settings);
    try {
      inTransaction(() -> config.insertConfig(settings));
      log.info("demo-seed: insertConfig finish");
    } catch (Exception ex) {
      log.error("demo-seed: insertConfig failed", ex);
      throw ex;
    }

    for (String file : catalog.listFixtureScripts()) {
      log.info("demo-seed: script start (fixtures) {}", file);
      try {
        inTransaction(() -> scripts.executeFixtureScript(file));
        log.info("demo-seed: script finish (fixtures) {}", file);
      } catch (Exception ex) {
        log.error("demo-seed: script failed (fixtures) {}", file, ex);
        throw ex;
      }
    }

    log.info("demo-seed: count start");
    try {
      SeedCounts counted = counts.count();
      log.info("demo-seed: count finish {}", counted);
    } catch (Exception ex) {
      log.error("demo-seed: count failed", ex);
      throw ex;
    }

    log.info("demo-seed: finish");
  }

  /** Runs {@code work} in one Spring JDBC transaction; rethrows checked failures as-is. */
  private void inTransaction(TxWork work) throws Exception {
    try {
      tx.executeWithoutResult(
          status -> {
            try {
              work.run();
            } catch (RuntimeException | Error ex) {
              throw ex;
            } catch (Exception ex) {
              throw new TxCheckedException(ex);
            }
          });
    } catch (TxCheckedException wrapped) {
      throw wrapped.cause;
    }
  }

  @FunctionalInterface
  private interface TxWork {
    void run() throws Exception;
  }

  /** Carries a checked failure out of {@link TransactionTemplate} without losing its type. */
  private static final class TxCheckedException extends RuntimeException {
    private final Exception cause;

    private TxCheckedException(Exception cause) {
      super(cause);
      this.cause = cause;
    }
  }
}

package com.kholodilin.demoseed.service;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.repository.DemoSeedConfigRepository;
import com.kholodilin.demoseed.repository.DemoSeedCountRepository;
import com.kholodilin.demoseed.repository.DemoSeedSchemaRepository;
import com.kholodilin.demoseed.repository.DemoSqlScriptCatalog;
import com.kholodilin.demoseed.repository.DemoSqlScriptExecutor;
import java.time.Duration;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Oneshot orchestrator: {@link #run} is the only public API. Schema wait (optional), transactional
 * bootstrap → insertConfig → fixtures, then catalog counts. Repositories own JDBC resources.
 */
@Service
public class DemoSeedService {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedService.class);

  private final DemoSqlScriptCatalog catalog;
  private final DemoSeedSchemaRepository schema;
  private final DemoSqlScriptExecutor scripts;
  private final DemoSeedConfigRepository config;
  private final DemoSeedCountRepository counts;
  private final Supplier<DemoSeedService> self;

  @Autowired
  public DemoSeedService(
      DemoSqlScriptCatalog catalog,
      DemoSeedSchemaRepository schema,
      DemoSqlScriptExecutor scripts,
      DemoSeedConfigRepository config,
      DemoSeedCountRepository counts,
      ObjectProvider<DemoSeedService> self) {
    this(catalog, schema, scripts, config, counts, self::getObject);
  }

  /** Tests may pass an explicit self supplier (for a transactional proxy). */
  public DemoSeedService(
      DemoSqlScriptCatalog catalog,
      DemoSeedSchemaRepository schema,
      DemoSqlScriptExecutor scripts,
      DemoSeedConfigRepository config,
      DemoSeedCountRepository counts,
      Supplier<DemoSeedService> self) {
    this.catalog = catalog;
    this.schema = schema;
    this.scripts = scripts;
    this.config = config;
    this.counts = counts;
    this.self = self;
  }

  /**
   * Full oneshot pipeline: optional schema wait → transactional fixtures → catalog counts. Never
   * swallows failures — each step logs ERROR then rethrows.
   */
  public void run(DemoSeedSettings settings) throws Exception {
    log.info(
        "demo-seed: start preset={} seed={} history={} base={} schemaWaitSeconds={}",
        settings.preset(),
        settings.seed(),
        settings.historyDays(),
        settings.baseDate(),
        settings.schemaWaitSeconds());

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

    self.get().loadFixtures(settings);

    log.info("demo-seed: count start");
    try {
      DemoSeedCountRepository.SeedCounts counted = counts.count();
      log.info(
          "demo-seed: count finish owners={} repos={} mock_logins={}",
          counted.owners(),
          counted.repositories(),
          counted.mockLogins());
    } catch (Exception ex) {
      log.error("demo-seed: count failed", ex);
      throw ex;
    }

    log.info("demo-seed: finish");
  }

  /**
   * Bootstrap {@code *.sql} → {@code demo_seed_config} insert → fixture {@code *.sql}, one Spring
   * JDBC transaction. Package-visible for the transactional proxy; not a public API.
   */
  @Transactional
  void loadFixtures(DemoSeedSettings settings) throws Exception {
    for (String file : catalog.listBootstrapScripts()) {
      log.info("demo-seed: script start (bootstrap) {}", file);
      try {
        scripts.executeBootstrapScript(file);
        log.info("demo-seed: script finish (bootstrap) {}", file);
      } catch (Exception ex) {
        log.error("demo-seed: script failed (bootstrap) {}", file, ex);
        throw ex;
      }
    }

    log.info(
        "demo-seed: insertConfig start preset={} seed={} users={} owners={} repos={} history={} base={}",
        settings.preset(),
        settings.seed(),
        settings.userCount(),
        settings.ownerCount(),
        settings.repositoryCount(),
        settings.historyDays(),
        settings.baseDate());
    try {
      config.insertConfig(
          settings.preset(),
          settings.seed(),
          settings.userCount(),
          settings.ownerCount(),
          settings.repositoryCount(),
          settings.historyDays(),
          settings.baseDate());
      log.info("demo-seed: insertConfig finish");
    } catch (RuntimeException ex) {
      log.error("demo-seed: insertConfig failed", ex);
      throw ex;
    }

    for (String file : catalog.listFixtureScripts()) {
      log.info("demo-seed: script start (fixtures) {}", file);
      try {
        scripts.executeFixtureScript(file);
        log.info("demo-seed: script finish (fixtures) {}", file);
      } catch (Exception ex) {
        log.error("demo-seed: script failed (fixtures) {}", file, ex);
        throw ex;
      }
    }
  }
}

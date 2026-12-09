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

/** Orchestrates schema wait then demo SQL fixtures; repositories own JDBC resources. */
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
    self.get().load(settings);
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
   * {@code *.sql} — each catalog in filename order. One Spring JDBC transaction.
   */
  @Transactional
  public void load(DemoSeedSettings settings) throws Exception {
    for (String file : catalog.listBootstrapScripts()) {
      scripts.executeBootstrapScript(file);
    }
    config.insertConfig(
        settings.preset(),
        settings.seed(),
        settings.userCount(),
        settings.ownerCount(),
        settings.repositoryCount(),
        settings.historyDays(),
        settings.baseDate());
    for (String file : catalog.listFixtureScripts()) {
      scripts.executeFixtureScript(file);
    }
  }

  public SeedCounts count() throws Exception {
    DemoSeedCountRepository.SeedCounts counted = counts.count();
    return new SeedCounts(counted.owners(), counted.repositories(), counted.mockLogins());
  }

  public record SeedCounts(long owners, long repositories, long mockLogins) {}
}

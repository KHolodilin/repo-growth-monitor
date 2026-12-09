package com.kholodilin.demoseed.service;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.model.DemoSeedSettings;
import com.kholodilin.demoseed.model.SeedCounts;
import com.kholodilin.demoseed.repository.DemoSeedConfigRepository;
import com.kholodilin.demoseed.repository.DemoSeedCountRepository;
import com.kholodilin.demoseed.repository.DemoSeedSchemaRepository;
import com.kholodilin.demoseed.repository.DemoSqlScriptCatalog;
import com.kholodilin.demoseed.repository.DemoSqlScriptExecutor;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Oneshot orchestrator: {@link #run} is the only public API. Schema wait (optional), then each
 * bootstrap script, {@code insertConfig}, and each fixture script (script apply is
 * {@code @Transactional} per call; config insert is a single statement), then catalog counts.
 * Repositories own JDBC resources. Script directories come from {@link DemoSeedProperties}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DemoSeedService {

  private final DemoSeedProperties properties;
  private final DemoSqlScriptCatalog catalog;
  private final DemoSeedSchemaRepository schema;
  private final DemoSqlScriptExecutor scripts;
  private final DemoSeedConfigRepository config;
  private final DemoSeedCountRepository counts;

  /**
   * Full oneshot pipeline. Never swallows failures — each step logs ERROR then rethrows. Each SQL
   * script runs in its own repository transaction; {@code insertConfig} is a single INSERT.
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

    String bootstrapDir = properties.normalizedBootstrapDir();
    for (String file : catalog.listBootstrapScripts()) {
      log.info("demo-seed: script start (bootstrap) {}", file);
      try {
        scripts.execute(bootstrapDir, file);
        log.info("demo-seed: script finish (bootstrap) {}", file);
      } catch (Exception ex) {
        log.error("demo-seed: script failed (bootstrap) {}", file, ex);
        throw ex;
      }
    }

    log.info("demo-seed: insertConfig start {}", settings);
    try {
      config.insertConfig(settings);
      log.info("demo-seed: insertConfig finish");
    } catch (RuntimeException ex) {
      log.error("demo-seed: insertConfig failed", ex);
      throw ex;
    }

    String fixturesDir = properties.normalizedFixturesDir();
    for (String file : catalog.listFixtureScripts()) {
      log.info("demo-seed: script start (fixtures) {}", file);
      try {
        scripts.execute(fixturesDir, file);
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
}

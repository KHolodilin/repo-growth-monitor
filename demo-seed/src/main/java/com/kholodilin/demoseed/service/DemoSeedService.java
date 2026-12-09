package com.kholodilin.demoseed.service;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.model.DemoSeedSettings;
import com.kholodilin.demoseed.model.SeedCounts;
import com.kholodilin.demoseed.repository.DemoSeedConfigRepository;
import com.kholodilin.demoseed.repository.DemoSeedCountRepository;
import com.kholodilin.demoseed.repository.DemoSeedSchemaRepository;
import com.kholodilin.demoseed.repository.DemoSqlScriptExecutor;
import com.kholodilin.demoseed.repository.DemoSqlScriptScanner;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Oneshot orchestrator: {@link #run} is the only public API. Schema wait (optional), then each
 * bootstrap script, {@code insertConfig}, and each fixture script (script apply is
 * {@code @Transactional} per call; config insert is a single statement), then catalog counts.
 * Repositories own JDBC resources. Script directories come from {@link DemoSeedProperties}; scanner
 * returns full classpath paths that the executor runs.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DemoSeedService {

  private final DemoSeedProperties properties;
  private final DemoSqlScriptScanner scanner;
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

    for (String path : scanner.list(properties.normalizedBootstrapDir())) {
      log.info("demo-seed: script start (bootstrap) {}", path);
      try {
        scripts.execute(path);
        log.info("demo-seed: script finish (bootstrap) {}", path);
      } catch (Exception ex) {
        log.error("demo-seed: script failed (bootstrap) {}", path, ex);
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

    for (String path : scanner.list(properties.normalizedFixturesDir())) {
      log.info("demo-seed: script start (fixtures) {}", path);
      try {
        scripts.execute(path);
        log.info("demo-seed: script finish (fixtures) {}", path);
      } catch (Exception ex) {
        log.error("demo-seed: script failed (fixtures) {}", path, ex);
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

package com.kholodilin.demoseed.service;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.model.DemoSeedSettings;
import com.kholodilin.demoseed.model.SeedCounts;
import com.kholodilin.demoseed.repository.DemoSeedCountRepository;
import com.kholodilin.demoseed.repository.DemoSeedParameterInserter;
import com.kholodilin.demoseed.repository.DemoSeedSchemaWaiter;
import com.kholodilin.demoseed.repository.DemoSqlScriptExecutor;
import com.kholodilin.demoseed.repository.DemoSqlScriptScanner;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Oneshot orchestrator: {@link #run} is the only public API. Reads {@link DemoSeedSettings} and
 * script directories from injected {@link DemoSeedProperties} only (via {@link
 * DemoSeedProperties#toSettings()}).
 *
 * <p>Pipeline: optional {@link DemoSeedSchemaWaiter}, {@link DemoSqlScriptScanner} + {@link
 * DemoSqlScriptExecutor} for bootstrap scripts, {@link DemoSeedParameterInserter#insert}, scanner +
 * executor for fixture scripts, then {@link DemoSeedCountRepository#count}. The scanner cleans dirs
 * and returns full classpath paths the executor runs. Each script {@code execute} is {@code
 * @Transactional}; parameter insert is a single statement.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DemoSeedService {

  private final DemoSeedProperties properties;
  private final DemoSqlScriptScanner scanner;
  private final DemoSeedSchemaWaiter schemaWaiter;
  private final DemoSqlScriptExecutor executor;
  private final DemoSeedParameterInserter paramInserter;
  private final DemoSeedCountRepository counts;

  /**
   * Full oneshot pipeline from {@link DemoSeedProperties}. Never swallows failures — each step logs
   * ERROR then rethrows. Each SQL script runs in its own executor transaction; {@link
   * DemoSeedParameterInserter#insert} is a single INSERT.
   */
  public void run() throws Exception {
    DemoSeedSettings settings = properties.toSettings();
    log.info("demo-seed: start {}", settings);

    if (settings.schemaWaitSeconds() > 0) {
      Duration timeout = Duration.ofSeconds(settings.schemaWaitSeconds());
      log.info("demo-seed: wait schema start timeout={}", timeout);
      try {
        schemaWaiter.waitForProductSchema(timeout);
        log.info("demo-seed: wait schema finish");
      } catch (Exception ex) {
        log.error("demo-seed: wait schema failed", ex);
        throw ex;
      }
    }

    for (String path : scanner.list(properties.getBootstrapDir())) {
      log.info("demo-seed: script start (bootstrap) {}", path);
      try {
        executor.execute(path);
        log.info("demo-seed: script finish (bootstrap) {}", path);
      } catch (Exception ex) {
        log.error("demo-seed: script failed (bootstrap) {}", path, ex);
        throw ex;
      }
    }

    log.info("demo-seed: insert start {}", settings);
    try {
      paramInserter.insert(settings);
      log.info("demo-seed: insert finish");
    } catch (RuntimeException ex) {
      log.error("demo-seed: insert failed", ex);
      throw ex;
    }

    for (String path : scanner.list(properties.getFixturesDir())) {
      log.info("demo-seed: script start (fixtures) {}", path);
      try {
        executor.execute(path);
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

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
 * DemoSqlScriptExecutor} for bootstrap scripts, {@link DemoSeedParameterInserter#write}, scanner +
 * executor for fixture scripts, then {@link DemoSeedCountRepository#count}. The scanner cleans dirs
 * and returns full classpath paths the executor runs. Each script {@code execute} is
 * {@code @Transactional}; {@code write} is a single INSERT.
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
   * DemoSeedParameterInserter#write} is a single INSERT.
   */
  public void run() throws Exception {
    DemoSeedSettings settings = properties.toSettings();
    log.info("demo-seed: start {}", settings);
    waitForSchema(settings);
    runScripts("bootstrap", properties.getBootstrapDir());
    writeConfig(settings);
    runScripts("fixtures", properties.getFixturesDir());
    countSeededRows();
    log.info("demo-seed: finish");
  }

  private void waitForSchema(DemoSeedSettings settings) throws Exception {
    if (settings.schemaWaitSeconds() <= 0) {
      return;
    }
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

  private void runScripts(String phase, String directory) throws Exception {
    for (String path : scanner.list(directory)) {
      log.info("demo-seed: script start ({}) {}", phase, path);
      try {
        executor.execute(path);
        log.info("demo-seed: script finish ({}) {}", phase, path);
      } catch (Exception ex) {
        log.error("demo-seed: script failed ({}) {}", phase, path, ex);
        throw ex;
      }
    }
  }

  private void writeConfig(DemoSeedSettings settings) {
    log.info("demo-seed: write start {}", settings);
    try {
      paramInserter.write(settings);
      log.info("demo-seed: write finish");
    } catch (RuntimeException ex) {
      log.error("demo-seed: write failed", ex);
      throw ex;
    }
  }

  private void countSeededRows() throws Exception {
    log.info("demo-seed: count start");
    try {
      SeedCounts counted = counts.count();
      log.info("demo-seed: count finish {}", counted);
    } catch (Exception ex) {
      log.error("demo-seed: count failed", ex);
      throw ex;
    }
  }
}

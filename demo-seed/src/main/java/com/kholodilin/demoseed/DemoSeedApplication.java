package com.kholodilin.demoseed;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.service.DemoSeedService;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Compose oneshot entrypoint: wait for backend Liquibase schema, apply demo SQL, exit.
 *
 * <p>Not part of the production application image.
 */
public final class DemoSeedApplication {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedApplication.class);

  private DemoSeedApplication() {}

  public static void main(String[] args) throws Exception {
    // Shared KH Labs banner from shared-resources (same classpath:banner.txt Boot apps use).
    try (InputStream in =
        DemoSeedApplication.class.getClassLoader().getResourceAsStream("banner.txt")) {
      if (in != null) {
        String version = "dev";
        Package pkg = DemoSeedApplication.class.getPackage();
        if (pkg != null) {
          String impl = pkg.getImplementationVersion();
          if (impl != null && !impl.isBlank()) {
            version = impl;
          }
        }
        System.out.print(
            new String(in.readAllBytes(), StandardCharsets.UTF_8)
                .replace("${application.version}", version));
      }
    }
    run(DemoSeedSettings.fromEnvironment());
  }

  /** Opens JDBC, wires repositories into the service, waits, loads, logs counts. */
  static void run(DemoSeedSettings settings) throws Exception {
    try (Connection connection = openConnection(settings)) {
      run(settings, DemoSeedFactory.create(connection));
    }
  }

  /** Testable entry: wait for schema, load fixtures, log counts (service already wired). */
  static void run(DemoSeedSettings settings, DemoSeedService service) throws Exception {
    log.info(
        "demo-seed: preset={} seed={} history={} base={} jdbc={}",
        settings.preset(),
        settings.seed(),
        settings.historyDays(),
        settings.baseDate(),
        settings.jdbcUrl());
    if (settings.schemaWaitSeconds() > 0) {
      service.waitForProductSchema(Duration.ofSeconds(settings.schemaWaitSeconds()));
    }
    service.load(settings);
    DemoSeedService.SeedCounts counts = service.count();
    log.info(
        "demo-seed: done owners={} repos={} mock_logins={}",
        counts.owners(),
        counts.repositories(),
        counts.mockLogins());
  }

  static Connection openConnection(DemoSeedSettings settings) throws Exception {
    return DriverManager.getConnection(
        settings.jdbcUrl(), settings.username(), settings.password());
  }
}

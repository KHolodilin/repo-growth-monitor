package com.kholodilin.demoseed;

import com.kholodilin.demoseed.configuration.DemoSeedConfiguration;
import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.service.DemoSeedService;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.util.StreamUtils;

/**
 * Compose oneshot entrypoint: wait for backend Liquibase schema, apply demo SQL, exit.
 *
 * <p>Not part of the production application image.
 */
public final class DemoSeedApplication {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedApplication.class);

  private DemoSeedApplication() {}

  public static void main(String[] args) throws Exception {
    printBanner();
    run(DemoSeedSettings.fromEnvironment(), loadProperties(args));
  }

  /** Boots a non-web context to bind {@link DemoSeedProperties} from {@code application.yml}. */
  static DemoSeedProperties loadProperties(String[] args) {
    try (ConfigurableApplicationContext context =
        new SpringApplicationBuilder(DemoSeedConfiguration.class)
            .web(WebApplicationType.NONE)
            .bannerMode(Banner.Mode.OFF)
            .run(args)) {
      return context.getBean(DemoSeedProperties.class);
    }
  }

  /** Opens JDBC, wires repositories into the service, waits, loads, logs counts. */
  static void run(DemoSeedSettings settings, DemoSeedProperties properties) throws Exception {
    try (Connection connection = openConnection(settings)) {
      run(settings, DemoSeedFactory.create(connection, properties));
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
    DriverManagerDataSource dataSource = new DriverManagerDataSource();
    dataSource.setUrl(settings.jdbcUrl());
    dataSource.setUsername(settings.username());
    dataSource.setPassword(settings.password());
    return dataSource.getConnection();
  }

  private static void printBanner() throws Exception {
    // Shared KH Labs banner from shared-resources (same classpath:banner.txt Boot apps use).
    ClassPathResource banner = new ClassPathResource("banner.txt");
    if (!banner.exists()) {
      return;
    }
    String version = "dev";
    Package pkg = DemoSeedApplication.class.getPackage();
    if (pkg != null) {
      String impl = pkg.getImplementationVersion();
      if (impl != null && !impl.isBlank()) {
        version = impl;
      }
    }
    System.out.print(
        StreamUtils.copyToString(banner.getInputStream(), StandardCharsets.UTF_8)
            .replace("${application.version}", version));
  }
}

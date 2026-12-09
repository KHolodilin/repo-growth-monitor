package com.kholodilin.demoseed;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.service.DemoSeedService;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.util.StreamUtils;
import org.springframework.util.StringUtils;

/**
 * Compose oneshot: Spring Boot binds {@code spring.datasource.*} + {@code demo-seed.*}, then seeds.
 *
 * <p>Not part of the production application image.
 */
@SpringBootApplication
@EnableConfigurationProperties(DemoSeedProperties.class)
public class DemoSeedApplication {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedApplication.class);

  public static void main(String[] args) throws Exception {
    int code = bootstrap(args);
    if (code != 0) {
      throw new IllegalStateException("demo-seed exited with code " + code);
    }
  }

  /** Banner + Boot run; returns process exit code (tests mock {@link SpringApplication}). */
  static int bootstrap(String[] args) throws Exception {
    printBanner(new ClassPathResource("banner.txt"));
    return SpringApplication.exit(SpringApplication.run(DemoSeedApplication.class, args));
  }

  @Bean
  ApplicationRunner demoSeedRunner(DataSource dataSource, DemoSeedProperties properties) {
    return args -> run(properties.toSettings(), DemoSeedFactory.create(dataSource, properties));
  }

  /** Testable entry: wait for schema, load fixtures, log counts (service already wired). */
  static void run(DemoSeedSettings settings, DemoSeedService service) throws Exception {
    log.info(
        "demo-seed: preset={} seed={} history={} base={}",
        settings.preset(),
        settings.seed(),
        settings.historyDays(),
        settings.baseDate());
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

  static void printBanner(Resource banner) throws Exception {
    if (!banner.exists()) {
      return;
    }
    String version = "dev";
    Package pkg = DemoSeedApplication.class.getPackage();
    if (pkg != null) {
      String impl = pkg.getImplementationVersion();
      if (StringUtils.hasText(impl)) {
        version = impl;
      }
    }
    System.out.print(
        StreamUtils.copyToString(banner.getInputStream(), StandardCharsets.UTF_8)
            .replace("${application.version}", version));
  }
}

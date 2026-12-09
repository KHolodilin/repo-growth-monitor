package com.kholodilin.demoseed;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.repository.DemoSeedJdbcRepository;
import com.kholodilin.demoseed.repository.DemoSqlScriptRepository;
import com.kholodilin.demoseed.service.DemoSeedService;
import java.nio.charset.StandardCharsets;
import javax.sql.DataSource;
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
 * Bootstrap only: banner + Spring Boot beans. Seeding lives in {@link DemoSeedService}.
 *
 * <p>Repository beans are declared here because ArchUnit forbids configuration → repository.
 *
 * <p>Not part of the production application image.
 */
@SpringBootApplication
@EnableConfigurationProperties(DemoSeedProperties.class)
public class DemoSeedApplication {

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
  DemoSqlScriptRepository demoSqlScriptRepository(DemoSeedProperties properties) {
    return new DemoSqlScriptRepository(properties.normalizedFixturesDir());
  }

  @Bean
  DemoSeedJdbcRepository demoSeedJdbcRepository(
      DataSource dataSource, DemoSqlScriptRepository scripts) {
    return new DemoSeedJdbcRepository(dataSource, scripts);
  }

  @Bean
  DemoSeedService demoSeedService(
      DemoSqlScriptRepository scripts, DemoSeedJdbcRepository jdbc) {
    return new DemoSeedService(scripts, jdbc);
  }

  @Bean
  ApplicationRunner demoSeedRunner(DemoSeedService service, DemoSeedProperties properties) {
    return args -> service.run(properties.toSettings());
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

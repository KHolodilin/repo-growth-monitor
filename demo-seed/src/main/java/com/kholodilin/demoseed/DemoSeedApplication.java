package com.kholodilin.demoseed;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.util.StreamUtils;
import org.springframework.util.StringUtils;

/**
 * Main-only bootstrap for the demo-seed oneshot. Components are stereotype-scanned.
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

package com.kholodilin.demoseed;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Main-only oneshot entry. Banner comes from Boot {@code classpath:banner.txt} (shared-resources).
 *
 * <p>Not part of the production application image.
 */
@SpringBootApplication
@EnableConfigurationProperties(DemoSeedProperties.class)
public class DemoSeedApplication {

  public static void main(String[] args) {
    System.exit(SpringApplication.exit(SpringApplication.run(DemoSeedApplication.class, args)));
  }
}

package com.kholodilin.demoseed;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.service.DemoSeedService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Oneshot entry: maps {@code demo-seed.*} into {@link DemoSeedService#run}. */
@Component
public class DemoSeedRunner implements ApplicationRunner {

  private final DemoSeedService service;
  private final DemoSeedProperties properties;

  public DemoSeedRunner(DemoSeedService service, DemoSeedProperties properties) {
    this.service = service;
    this.properties = properties;
  }

  @Override
  public void run(ApplicationArguments args) throws Exception {
    service.run(properties.toSettings());
  }
}

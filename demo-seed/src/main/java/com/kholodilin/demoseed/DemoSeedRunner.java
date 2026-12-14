package com.kholodilin.demoseed;

import com.kholodilin.demoseed.service.DemoSeedService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Oneshot entry: runs {@link DemoSeedService#run} (settings/dirs from {@code demo-seed.*}). */
@Component
@RequiredArgsConstructor
public class DemoSeedRunner implements ApplicationRunner {

  private final DemoSeedService service;

  @Override
  public void run(ApplicationArguments args) throws Exception {
    service.run();
  }
}

package com.kholodilin.demoseed;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.kholodilin.demoseed.service.DemoSeedService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;

class DemoSeedRunnerTest {

  @Test
  void runDelegatesToService() throws Exception {
    DemoSeedService service = mock(DemoSeedService.class);

    new DemoSeedRunner(service).run(mock(ApplicationArguments.class));

    verify(service).run();
  }
}

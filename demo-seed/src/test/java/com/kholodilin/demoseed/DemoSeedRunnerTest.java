package com.kholodilin.demoseed;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.service.DemoSeedService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;

class DemoSeedRunnerTest {

  @Test
  void runDelegatesToServiceWithSettings() throws Exception {
    DemoSeedProperties properties = new DemoSeedProperties();
    properties.setSchemaWaitSeconds(0);
    DemoSeedService service = mock(DemoSeedService.class);

    new DemoSeedRunner(service, properties).run(mock(ApplicationArguments.class));

    verify(service).run(properties.toSettings());
  }
}

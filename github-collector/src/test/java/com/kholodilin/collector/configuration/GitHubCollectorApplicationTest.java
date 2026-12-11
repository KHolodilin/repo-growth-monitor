package com.kholodilin.collector.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.GitHubCollectorApplication;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

class GitHubCollectorApplicationTest {
  @Test
  void mainSetsCollectorNodeDefaultProfileAndRuns() {
    try (MockedConstruction<SpringApplication> mocked =
        mockConstruction(
            SpringApplication.class,
            (mock, context) ->
                when(mock.run(any(String[].class)))
                    .thenReturn(org.mockito.Mockito.mock(ConfigurableApplicationContext.class)))) {
      GitHubCollectorApplication.main(new String[] {"--spring.main.web-application-type=none"});

      assertThat(mocked.constructed()).hasSize(1);
      SpringApplication app = mocked.constructed().getFirst();
      verify(app).setDefaultProperties(Map.of("spring.profiles.default", "collector-node"));
      verify(app).run(any(String[].class));
    }
  }
}

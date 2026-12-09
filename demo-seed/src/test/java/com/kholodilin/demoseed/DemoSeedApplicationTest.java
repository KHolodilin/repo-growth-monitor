package com.kholodilin.demoseed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

class DemoSeedApplicationTest {

  @Test
  void runReturnsZeroWhenSpringExitsZero() {
    ConfigurableApplicationContext context = mock(ConfigurableApplicationContext.class);
    try (MockedStatic<SpringApplication> spring = mockStatic(SpringApplication.class)) {
      spring
          .when(() -> SpringApplication.run(DemoSeedApplication.class, new String[0]))
          .thenReturn(context);
      spring.when(() -> SpringApplication.exit(context)).thenReturn(0);

      assertThat(DemoSeedApplication.run(new String[0])).isZero();
    }
  }

  @Test
  void runReturnsNonZeroWhenSpringExitsNonZero() {
    ConfigurableApplicationContext context = mock(ConfigurableApplicationContext.class);
    try (MockedStatic<SpringApplication> spring = mockStatic(SpringApplication.class)) {
      spring
          .when(() -> SpringApplication.run(DemoSeedApplication.class, new String[0]))
          .thenReturn(context);
      spring.when(() -> SpringApplication.exit(context)).thenReturn(2);

      assertThat(DemoSeedApplication.run(new String[0])).isEqualTo(2);
    }
  }
}

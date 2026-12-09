package com.kholodilin.demoseed;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

class DemoSeedApplicationTest {

  @Test
  void isThinMainOnlyEntrypoint() throws Exception {
    assertThat(DemoSeedApplication.class.getAnnotation(SpringBootApplication.class)).isNotNull();
    assertThat(DemoSeedApplication.class.getAnnotation(EnableConfigurationProperties.class))
        .isNotNull();
    assertThat(DemoSeedApplication.class.getDeclaredMethod("main", String[].class)).isNotNull();
    assertThat(
            Arrays.stream(DemoSeedApplication.class.getDeclaredMethods())
                .map(Method::getName)
                .filter(name -> !name.startsWith("$")))
        .containsExactly("main");
  }
}

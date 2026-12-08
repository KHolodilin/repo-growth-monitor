package com.kholodilin.repogrowth.common.config;

import com.kholodilin.repogrowth.common.model.northstar.NorthstarFixtureGenerator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the framework-free northstar fixture generator into the Spring context. */
@Configuration
public class NorthstarSeedConfiguration {

  @Bean
  NorthstarFixtureGenerator northstarFixtureGenerator() {
    return new NorthstarFixtureGenerator();
  }
}

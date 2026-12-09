package com.kholodilin.demoseed.configuration;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/** Property binding without DataSource auto-config (unit / properties tests). */
@SpringBootConfiguration
@EnableConfigurationProperties(DemoSeedProperties.class)
public class DemoSeedConfiguration {}

package com.kholodilin.demoseed.configuration;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/** Thin Boot configuration for the demo-seed oneshot (no web stack). */
@SpringBootConfiguration
@EnableAutoConfiguration
@EnableConfigurationProperties(DemoSeedProperties.class)
public class DemoSeedConfiguration {}

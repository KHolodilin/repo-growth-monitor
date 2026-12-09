package com.kholodilin.collector.configuration;

import com.kholodilin.collector.service.collection.AccessCheckCollector;
import com.kholodilin.collector.service.collection.AssignedTaskCollectionService;
import com.kholodilin.collector.service.collection.SearchTaskCollector;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

/**
 * Registers assigned-collection {@code @Service} beans under {@code configuration..} (ArchUnit).
 * Conditions match {@link CollectorExecutionConfiguration}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
@ComponentScan(
    basePackageClasses = AssignedTaskCollectionService.class,
    useDefaultFilters = false,
    includeFilters =
        @ComponentScan.Filter(
            type = FilterType.ASSIGNABLE_TYPE,
            classes = {
              AssignedTaskCollectionService.class,
              AccessCheckCollector.class,
              SearchTaskCollector.class
            }))
public class AssignedCollectionConfiguration {}

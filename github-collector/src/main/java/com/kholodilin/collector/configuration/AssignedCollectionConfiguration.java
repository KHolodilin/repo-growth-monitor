package com.kholodilin.collector.configuration;

import com.kholodilin.collector.service.collection.AccessCheckCollector;
import com.kholodilin.collector.service.collection.AssignedTaskCollectionService;
import com.kholodilin.collector.service.collection.CollectionSnapshotAssembler;
import com.kholodilin.collector.service.collection.DiscoveryTaskCollector;
import com.kholodilin.collector.service.collection.GrowthEventsTaskCollector;
import com.kholodilin.collector.service.collection.LanguagesTaskCollector;
import com.kholodilin.collector.service.collection.PopularSourcesTaskCollector;
import com.kholodilin.collector.service.collection.RepositoryCoreCollector;
import com.kholodilin.collector.service.collection.SearchTaskCollector;
import com.kholodilin.collector.service.collection.StatsTaskCollector;
import com.kholodilin.collector.service.collection.TaskTypeDispatcher;
import com.kholodilin.collector.service.collection.TrafficTaskCollector;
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
              RepositoryCoreCollector.class,
              StatsTaskCollector.class,
              GrowthEventsTaskCollector.class,
              DiscoveryTaskCollector.class,
              AccessCheckCollector.class,
              TrafficTaskCollector.class,
              LanguagesTaskCollector.class,
              PopularSourcesTaskCollector.class,
              SearchTaskCollector.class,
              CollectionSnapshotAssembler.class,
              TaskTypeDispatcher.class
            }))
public class AssignedCollectionConfiguration {}

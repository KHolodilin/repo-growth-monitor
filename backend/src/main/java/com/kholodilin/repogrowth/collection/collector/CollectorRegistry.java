package com.kholodilin.repogrowth.collection.collector;

import com.kholodilin.repogrowth.collection.domain.CollectionJobType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Component
public class CollectorRegistry {

    private final Map<CollectionJobType, Collector> collectors = new EnumMap<>(CollectionJobType.class);

    public CollectorRegistry(List<Collector> collectorList) {
        for (Collector collector : collectorList) {
            collectors.put(collector.type(), collector);
        }
        log.info(
                "Registered collectors types={}",
                collectors.keySet().stream().map(Enum::name).sorted().collect(Collectors.joining(","))
        );
    }

    public Collector get(CollectionJobType type) {
        Collector collector = collectors.get(type);
        if (collector == null) {
            log.error("No collector registered for jobType={}", type);
            throw new IllegalStateException("No collector for " + type);
        }
        return collector;
    }
}

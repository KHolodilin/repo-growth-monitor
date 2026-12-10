package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.TrafficDay;
import com.kholodilin.collector.integration.github.AssignedGithubClient;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.TrafficDayAccumulator;
import com.kholodilin.collector.model.github.TrafficSeries;
import com.kholodilin.collector.service.ObservationCheckpoint;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** {@code TRAFFIC} collector. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class TrafficTaskCollector {
  private final ObservationCheckpoint checkpoint;
  private final AssignedGithubClient github;

  public void collect(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    TrafficSeries views =
        checkpoint.get(context, "views", TrafficSeries.class, () -> github.views(origin, job));
    TrafficSeries clones =
        checkpoint.get(context, "clones", TrafficSeries.class, () -> github.clones(origin, job));
    draft.traffic.addAll(mergeTraffic(views, clones));
  }

  static List<TrafficDay> mergeTraffic(TrafficSeries views, TrafficSeries clones) {
    Map<LocalDate, TrafficDayAccumulator> days = new TreeMap<>();
    for (var bucket : views.buckets()) {
      TrafficDayAccumulator day =
          days.computeIfAbsent(bucket.date(), k -> new TrafficDayAccumulator());
      day.views = bucket.count();
      day.uniqueViews = bucket.uniques();
    }
    for (var bucket : clones.buckets()) {
      TrafficDayAccumulator day =
          days.computeIfAbsent(bucket.date(), k -> new TrafficDayAccumulator());
      day.clones = bucket.count();
      day.uniqueClones = bucket.uniques();
    }
    List<TrafficDay> traffic = new ArrayList<>();
    days.forEach((date, day) ->
        traffic.add(
            new TrafficDay(date, day.views, day.uniqueViews, day.clones, day.uniqueClones)));
    return traffic;
  }
}

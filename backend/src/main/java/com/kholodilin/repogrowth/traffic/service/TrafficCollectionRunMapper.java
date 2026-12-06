package com.kholodilin.repogrowth.traffic.service;

import com.kholodilin.repogrowth.common.api.CollectionRunResponses.CollectionJobResponse;
import com.kholodilin.repogrowth.common.api.CollectionRunResponses.CollectionRunResponse;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJob;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionRun;
import org.springframework.stereotype.Component;

/**
 * Maps a collection run to the {@code lastCollection} JSON shape. Uses the shared {@link
 * com.kholodilin.repogrowth.common.api.CollectionRunResponses} wire DTOs so traffic stays
 * wire-compatible with collection without importing the collection module.
 */
@Component
public class TrafficCollectionRunMapper {

  private final TrafficCollectionProbe collections;

  public TrafficCollectionRunMapper(TrafficCollectionProbe collections) {
    this.collections = collections;
  }

  public CollectionRunResponse toResponse(TrafficCollectionRun run) {
    return new CollectionRunResponse(
        run.id(),
        run.repositoryId(),
        run.businessDate().toString(),
        run.status(),
        run.plannedJobs(),
        run.successfulJobs(),
        run.failedJobs(),
        run.createdAt(),
        run.completedAt(),
        collections.findByRun(run.id()).stream().map(TrafficCollectionRunMapper::toJob).toList());
  }

  private static CollectionJobResponse toJob(TrafficCollectionJob job) {
    return new CollectionJobResponse(
        job.id(),
        job.jobType(),
        job.status().name(),
        job.attempt(),
        job.errorCode(),
        job.errorMessage(),
        job.startedAt(),
        job.completedAt());
  }
}

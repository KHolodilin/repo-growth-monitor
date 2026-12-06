package com.kholodilin.repogrowth.traffic.service;

import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJob;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionRun;
import com.kholodilin.repogrowth.traffic.repository.TrafficCollectionReadJdbcRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Collection run/job reads for traffic-gap and last-collection projections. */
@Service
public class TrafficCollectionProbe {

  private final TrafficCollectionReadJdbcRepository collections;

  public TrafficCollectionProbe(TrafficCollectionReadJdbcRepository collections) {
    this.collections = collections;
  }

  public Optional<TrafficCollectionRun> find(long repositoryId, LocalDate businessDate) {
    return collections.find(repositoryId, businessDate);
  }

  public Optional<TrafficCollectionRun> latestForRepository(long repositoryId) {
    return collections.latestForRepository(repositoryId);
  }

  public List<TrafficCollectionJob> findByRun(long runId) {
    return collections.findByRun(runId);
  }
}

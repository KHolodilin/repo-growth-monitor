package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.model.CollectionRun;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Legacy local planner removed; Collector orchestration owns scheduling. */
@Service
public class CollectionPlanner {

  @Transactional
  public int planAll(LocalDate businessDate) {
    return planAll(businessDate, false);
  }

  @Transactional
  public int planAll(LocalDate businessDate, boolean snapshotDue) {
    throw unavailable();
  }

  @Transactional
  public CollectionRun planRepository(long repositoryId, LocalDate businessDate) {
    return planRepository(repositoryId, businessDate, false, false);
  }

  @Transactional
  public CollectionRun planRepository(
      long repositoryId, LocalDate businessDate, boolean recollect) {
    return planRepository(repositoryId, businessDate, recollect, false);
  }

  @Transactional
  public CollectionRun planRepository(
      long repositoryId, LocalDate businessDate, boolean recollect, boolean snapshotDue) {
    throw unavailable();
  }

  private static ApiException unavailable() {
    return ApiException.serviceUnavailable("Collector orchestration is required");
  }
}

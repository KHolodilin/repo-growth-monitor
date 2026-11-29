package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.common.api.ApiException;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Legacy local topic planner removed; Collector orchestration owns scheduling. */
@Service
public class TopicPlanner {

  @Transactional
  public int planAll(LocalDate businessDate) {
    return planAll(businessDate, false);
  }

  @Transactional
  public int planAll(LocalDate businessDate, boolean snapshotDue) {
    throw unavailable();
  }

  @Transactional
  public int planRepository(long repositoryId, LocalDate businessDate) {
    throw unavailable();
  }

  @Transactional
  public long planWatch(long topicWatchId, long repositoryId, LocalDate businessDate) {
    throw unavailable();
  }

  private static ApiException unavailable() {
    return ApiException.serviceUnavailable("Collector orchestration is required");
  }
}

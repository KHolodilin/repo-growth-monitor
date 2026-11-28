package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.SearchSettings;
import com.kholodilin.repogrowth.search.repository.SearchQueryJdbcRepository;
import com.kholodilin.repogrowth.search.repository.SearchRunJdbcRepository;
import java.time.LocalDate;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SearchPlanner {

  public SearchPlanner(
      SearchQueryJdbcRepository queryRepository,
      SearchRunJdbcRepository runRepository,
      SearchSettings searchSettings) {
    Objects.requireNonNull(queryRepository);
    Objects.requireNonNull(runRepository);
    Objects.requireNonNull(searchSettings);
  }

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
  public long planQuery(long searchQueryId, long repositoryId, LocalDate businessDate) {
    throw unavailable();
  }

  private static ApiException unavailable() {
    return ApiException.serviceUnavailable("Collector orchestration is required");
  }
}

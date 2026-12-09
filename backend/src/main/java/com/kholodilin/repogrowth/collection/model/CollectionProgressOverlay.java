package com.kholodilin.repogrowth.collection.model;

import java.util.List;
import java.util.Map;
import com.kholodilin.repogrowth.portfolio.model.DashboardResponse;

/**
 * Collection-owned progress projection for portfolio merge. Portfolio applies this onto its
 * DashboardResponse without collection importing portfolio types.
 */
public record CollectionProgressOverlay(
    ActiveSummary active, Map<Long, List<JobView>> jobsByRepository) {

  public record ActiveSummary(String status, int successfulJobs, int plannedJobs) {}

  public record JobView(String jobType, String status, String errorMessage) {}
}

package com.kholodilin.repogrowth.catalog.service;

import java.time.LocalDate;
import java.util.List;

/** Shared competitor card payload for search and topics. */
public record CompetitorCard(
    long githubRepositoryId,
    String fullName,
    String description,
    String htmlUrl,
    List<String> topics,
    List<HealthCheckItem> discoverability,
    List<CompetitorPoint> points) {
  public record CompetitorPoint(LocalDate date, Integer stars, Integer forks) {}
}

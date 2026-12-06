package com.kholodilin.repogrowth.events.model;

import java.time.Instant;
import java.util.List;

/** Repository fields needed for growth-event detection (plain model, not a wire DTO). */
public record ActivityRepository(
    String description,
    String htmlUrl,
    Instant updatedAt,
    List<String> topics,
    String homepage,
    int stargazersCount,
    int forksCount) {

  public List<String> topicsOrEmpty() {
    if (topics == null || topics.isEmpty()) {
      return List.of();
    }
    return topics.stream()
        .filter(name -> name != null && !name.isBlank())
        .map(String::trim)
        .distinct()
        .sorted()
        .toList();
  }
}

package com.kholodilin.collector.model.github;

import java.time.Instant;
import java.util.List;

/** Typed repository facts extracted from GitHub (no wire JSON). */
public record RepositoryObservation(
    String githubId,
    String name,
    String fullName,
    String description,
    boolean privateRepository,
    String visibility,
    String defaultBranch,
    String language,
    boolean fork,
    boolean archived,
    long stars,
    Long watchers,
    long forks,
    long openIssues,
    String htmlUrl,
    Instant createdAt,
    Instant updatedAt,
    Instant pushedAt,
    OwnerObservation owner,
    List<String> topics,
    String homepage,
    String licenseKey) {
  public RepositoryObservation {
    topics = topics == null ? List.of() : List.copyOf(topics);
  }

  public record OwnerObservation(
      String githubId, String login, String type, String avatarUrl, String htmlUrl) {}
}

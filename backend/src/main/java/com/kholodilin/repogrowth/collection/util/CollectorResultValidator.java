package com.kholodilin.repogrowth.collection.util;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** Validates collector result snapshots before history application. */
public final class CollectorResultValidator {
  private CollectorResultValidator() {}

  public static void validate(ResultDelivery result, JobRequest job) {
    if (result.snapshot() == null) return;
    var snapshot = result.snapshot();
    if (!snapshot.complete())
      throw ApiException.validation(
          "Incomplete observations cannot be applied as a successful result");
    bounds(snapshot);
    if (job.type() == TaskType.SEARCH_QUERY || job.type() == TaskType.TOPIC_WATCH) {
      rankings(snapshot, job);
    }
    if (job.type() == TaskType.STATS || job.type() == TaskType.GROWTH_EVENTS) {
      repositoryObservation(snapshot, job);
    }
    if (job.type() == TaskType.LANGUAGES) {
      languages(snapshot);
    }
  }

  private static void languages(Snapshot snapshot) {
    LanguageBytesObservation languages = snapshot.languages();
    if (languages == null) throw ApiException.validation("Language observation is required");
    for (LanguageBytes row : languages.entries()) languageBytes(row.bytes());
  }

  private static void bounds(Snapshot snapshot) {
    for (Long value : snapshot.metrics().values()) bounded(value);
    LanguageBytesObservation languages = snapshot.languages();
    if (languages != null) {
      for (LanguageBytes row : languages.entries()) languageBytes(row.bytes());
    }
    for (var day : snapshot.traffic()) {
      bounded(day.views());
      bounded(day.visitors());
      bounded(day.clones());
      bounded(day.uniqueCloners());
    }
    for (var row : snapshot.sources()) {
      bounded(row.views());
      bounded(row.visitors());
    }
    if (snapshot.totalResults() != null) bounded(snapshot.totalResults());
  }

  private static void rankings(Snapshot snapshot, JobRequest job) {
    if (snapshot.totalResults() == null
        || snapshot.rankings().size()
            > Objects.requireNonNullElse(job.parameters().resultLimit(), 50))
      throw ApiException.validation("Invalid ranking window");
    int expected = 1;
    Set<String> ids = new HashSet<>();
    for (var row : snapshot.rankings()) {
      if (row.position() != expected++ || !ids.add(row.githubId()))
        throw ApiException.validation("Invalid ranking positions");
      bounded(row.stars());
      bounded(row.forks());
    }
  }

  private static void repositoryObservation(Snapshot snapshot, JobRequest job) {
    RepositoryObservation remote = snapshot.repository();
    if (remote == null) throw ApiException.validation("Repository observation is required");
    requireComplete(remote);
    if (job.repository() != null && !remote.githubId().equals(job.repository().githubId()))
      throw ApiException.validation("Source repository identity mismatch");
  }

  private static void requireComplete(RepositoryObservation remote) {
    if (blank(remote.githubId()) || blank(remote.fullName()))
      throw ApiException.validation("Repository observation is incomplete");
  }

  private static boolean blank(String value) {
    return value == null || value.isBlank();
  }

  private static void bounded(Long value) {
    if (value != null && (value < 0 || value > Integer.MAX_VALUE))
      throw ApiException.validation("Observation is outside supported bounds");
  }

  private static void languageBytes(long bytes) {
    if (bytes < 0) throw ApiException.validation("Observation is outside supported bounds");
  }
}

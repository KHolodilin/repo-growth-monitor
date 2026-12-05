package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.repogrowth.catalog.repository.PublicHtmlJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.PublicationSettings;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * HTML pretty-path gate for {@code /owner} and {@code /owner/repo}. Not a JSON read API — resource
 * GETs live under {@code /api/v1/owners} and {@code /api/v1/repositories/{id}}.
 */
@Service
@Transactional(readOnly = true)
public class PublicHtmlService {

  private final PublicationAccess policy;
  private final PublicationSettings settings;
  private final PublicHtmlJdbcRepository reads;

  public PublicHtmlService(
      PublicationAccess policy, PublicationSettings settings, PublicHtmlJdbcRepository reads) {
    this.policy = policy;
    this.settings = settings;
    this.reads = reads;
  }

  public PublicationAccess.Resolved resolve(String path) {
    return policy.resolve(path);
  }

  public List<Long> scope(String owner, String repository, PublicationAccess.Module module) {
    var resolved = policy.resolve("/" + owner + (repository == null ? "" : "/" + repository));
    String flag =
        switch (module) {
          case DASHBOARD -> "public_dashboard_enabled";
          case TRAFFIC -> "public_traffic_enabled";
          case STATS -> "public_stats_enabled";
          case SEARCH -> "public_search_enabled";
          case TOPICS -> "public_topics_enabled";
          case GROWTH_EVENTS -> "public_growth_events_enabled";
        };
    var ids =
        reads.scopedRepositoryIds(resolved.ownerId(), resolved.repositoryId(), flag, ageMillis());
    if (ids.isEmpty()) {
      throw missing();
    }
    return ids;
  }

  public void validateDefinition(String owner, String repository, boolean topics, long id) {
    long parent = parent(topics, id);
    if (!scope(owner, repository, PublicationAccess.Module.DASHBOARD).contains(parent)) {
      throw missing();
    }
  }

  public long validateTopic(String owner, String repository, String topic) {
    if (topic == null || topic.isBlank() || topic.length() > 200) {
      throw missing();
    }
    var ids = scope(owner, repository, PublicationAccess.Module.TOPICS);
    var rows = reads.topicWatchByTopic(ids, topic);
    if (rows.isEmpty()) {
      throw missing();
    }
    return ((Number) rows.getFirst().get("id")).longValue();
  }

  private long parent(boolean topics, long id) {
    var rows = reads.parentDefinitionOrRun(topics, id, false);
    if (rows.isEmpty()) {
      throw missing();
    }
    long repository = ((Number) rows.getFirst().get("repository_id")).longValue();
    if (topics
        ? !policy.allows(repository, PublicationAccess.Module.TOPICS)
        : !policy.allows(repository, PublicationAccess.Module.SEARCH)) {
      throw missing();
    }
    return repository;
  }

  private long ageMillis() {
    return settings.verificationMaxAge().toMillis();
  }

  private static ApiException missing() {
    return ApiException.notFound("Page not found");
  }
}

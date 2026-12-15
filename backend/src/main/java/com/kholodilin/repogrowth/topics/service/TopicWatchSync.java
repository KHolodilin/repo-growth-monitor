package com.kholodilin.repogrowth.topics.service;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.common.model.PriorTrackedRank;
import com.kholodilin.repogrowth.topics.model.TopicWatch;
import com.kholodilin.repogrowth.topics.model.TopicWatchSettings;
import com.kholodilin.repogrowth.topics.repository.TopicRunJdbcRepository;
import com.kholodilin.repogrowth.topics.repository.TopicWatchJdbcRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@RequiredArgsConstructor
@Service
public class TopicWatchSync {

  private final CatalogSnapshotApply catalog;
  private final TopicWatchJdbcRepository watchRepository;
  private final TopicRunJdbcRepository topicRuns;
  private final TopicWatchSettings topicWatchSettings;

  public void syncTracked() {
    for (Repository repository : catalog.findTracked()) {
      sync(repository);
    }
  }

  public List<TopicWatch> sync(long repositoryId) {
    return catalog.findById(repositoryId).map(this::sync).orElse(List.of());
  }

  public List<TopicWatch> listByRepository(long repositoryId) {
    return watchRepository.findByRepository(repositoryId);
  }

  public List<TopicWatch> listEnabledByRepository(long repositoryId, boolean allLanguages) {
    return watchRepository.findEnabledByRepository(repositoryId, allLanguages);
  }

  public TopicWatch requireWatch(long id) {
    return watchRepository
        .findById(id)
        .orElseThrow(() ->
            com.kholodilin.repogrowth.common.api.ApiException.notFound("Topic watch not found"));
  }

  /** Prior SUCCESS observation for B1 previous-in-top freeze. */
  public PriorTrackedRank priorSuccessfulRank(long topicWatchId) {
    return topicRuns
        .latestSuccessfulTrackedPosition(topicWatchId)
        .map(last -> PriorTrackedRank.of(last.position()))
        .orElseGet(PriorTrackedRank::none);
  }

  public List<TopicWatch> sync(Repository repository) {
    List<String> topics = catalog.topics(repository.id());
    String language = blankToNull(repository.language());
    Set<String> desired = new HashSet<>();
    for (String topic : topics) {
      desired.add(key(topic, null));
      if (language != null) {
        desired.add(key(topic, language));
      }
    }
    List<TopicWatch> existing = watchRepository.findByRepository(repository.id());
    Set<String> seen = new HashSet<>();
    for (TopicWatch watch : existing) {
      String key = key(watch.topic(), watch.language());
      seen.add(key);
      boolean shouldEnable = desired.contains(key);
      if (watch.enabled() != shouldEnable) {
        watchRepository.setEnabled(watch.id(), shouldEnable);
      }
    }
    for (String topic : topics) {
      if (!seen.contains(key(topic, null))) {
        watchRepository.insert(
            repository.id(), topic, null, topicWatchSettings.defaultResultLimit());
      }
      if (language != null && !seen.contains(key(topic, language))) {
        watchRepository.insert(
            repository.id(), topic, language, topicWatchSettings.defaultResultLimit());
      }
    }
    return watchRepository.findByRepository(repository.id());
  }

  private static String key(String topic, String language) {
    String lang =
        language == null || language.isBlank() ? "" : language.trim().toLowerCase(Locale.ROOT);
    return topic.trim().toLowerCase(Locale.ROOT) + "\n" + lang;
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}

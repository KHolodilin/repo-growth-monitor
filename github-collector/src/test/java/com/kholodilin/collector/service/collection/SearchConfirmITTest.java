package com.kholodilin.collector.service.collection;

import static org.assertj.core.api.Assertions.assertThat;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.integration.github.GitHubObservationMapper;
import com.kholodilin.collector.integration.github.IssuePullObservationMapping;
import com.kholodilin.collector.integration.github.ContentObservationMapping;
import com.kholodilin.collector.integration.github.RepositoryObservationMapping;
import com.kholodilin.collector.integration.github.TrafficSearchObservationMapping;
import com.kholodilin.collector.model.github.SearchObservation;
import com.kholodilin.collector.util.SearchCompleteness;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * IT34-shaped: confirmation only when history requires it; incomplete pages never confirm absence;
 * tracked position can be null without false loss when history is known absent (TZ §7.3).
 */
class SearchConfirmITTest {
  private final GitHubObservationMapper mapper =
      new GitHubObservationMapper(
          new RepositoryObservationMapping(),
          new IssuePullObservationMapping(),
          new ContentObservationMapping(),
          new TrafficSearchObservationMapping());
  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void unknownHistoryRequestsConfirmation() {
    assertThat(SearchTaskCollector.shouldConfirmAbsence(job(null))).isTrue();
  }

  @Test
  void knownPriorAbsenceSkipsConfirmation() {
    assertThat(SearchTaskCollector.shouldConfirmAbsence(job(false))).isFalse();
  }

  @Test
  void incompletePrimaryBlocksAbsenceRecording() {
    SearchObservation page =
        mapper.search(
            json.readTree(
                """
                {"total_count":100,"incomplete_results":true,
                 "items":[{"id":1,"private":false,"full_name":"a/b","stargazers_count":1,"forks_count":0}]}
                """),
            "999");
    assertThat(page.trackedPosition()).isNull();
    assertThat(SearchCompleteness.mayRecordAbsence(page, 50)).isFalse();
  }

  @Test
  void stableAbsenceOnCompletePageIsAllowed() {
    SearchObservation page =
        mapper.search(
            json.readTree(
                """
                {"total_count":3,"incomplete_results":false,
                 "items":[
                   {"id":1,"private":false,"full_name":"a/one","stargazers_count":1,"forks_count":0},
                   {"id":2,"private":false,"full_name":"a/two","stargazers_count":1,"forks_count":0},
                   {"id":3,"private":false,"full_name":"a/three","stargazers_count":1,"forks_count":0}
                 ]}
                """),
            "404");
    assertThat(page.trackedPosition()).isNull();
    assertThat(SearchCompleteness.mayRecordAbsence(page, 50)).isTrue();
    assertThat(SearchTaskCollector.shouldConfirmAbsence(job(false))).isFalse();
  }

  @Test
  void droppedFromTopWithShortPageBlocksRecordedAbsence() {
    SearchObservation incomplete =
        mapper.search(
            json.readTree(
                """
                {"total_count":50,"incomplete_results":false,
                 "items":[{"id":1,"private":false,"full_name":"a/x","stargazers_count":0,"forks_count":0}]}
                """),
            "10");
    assertThat(SearchTaskCollector.shouldConfirmAbsence(job(true))).isTrue();
    assertThat(SearchCompleteness.mayRecordAbsence(incomplete, 50)).isFalse();
    assertThat(SearchCompleteness.isCompletePage(incomplete, 50)).isFalse();
  }

  private static JobRequest job(Boolean previouslyInTop) {
    return new JobRequest(
        2,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.SEARCH_QUERY,
        new RepositoryTarget("10", "o", "tracked"),
        LocalDate.parse("2026-12-15"),
        1L,
        new Parameters("lang:java", null, null, 50, "stars", "desc", true, previouslyInTop),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        null);
  }
}
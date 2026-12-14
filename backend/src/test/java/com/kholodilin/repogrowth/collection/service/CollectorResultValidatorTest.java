package com.kholodilin.repogrowth.collection.service;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.LanguageBytes;
import com.kholodilin.collector.contracts.CollectorProtocol.LanguageBytesObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Metric;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.contracts.CollectorProtocol.TrafficDay;
import com.kholodilin.repogrowth.collection.util.CollectorResultValidator;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CollectorResultValidatorTest {

  private static final Instant AT = Instant.parse("2026-06-01T12:00:00Z");
  private static final UUID JOB = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
  private static final UUID ATTEMPT = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");

  @Test
  void nullSnapshotSkipsValidation() {
    var job = statsJob();
    var result =
        new ResultDelivery(
            VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            JOB,
            JOB,
            ATTEMPT,
            TaskType.STATS,
            "202",
            JobState.FAILED,
            null,
            new com.kholodilin.collector.contracts.CollectorProtocol.Failure(
                com.kholodilin.collector.contracts.CollectorProtocol.ErrorCode.SOURCE_UNAVAILABLE,
                false,
                "missing",
                null));
    assertThatCode(() -> CollectorResultValidator.validate(result, job)).doesNotThrowAnyException();
  }

  @Test
  void incompleteSnapshotIsRejected() {
    var snapshot =
        Snapshot.of(AT, false, Map.of(), null, List.of(), List.of(), List.of(), null, null);
    assertThatThrownBy(
            () -> CollectorResultValidator.validate(delivery(snapshot, TaskType.STATS), statsJob()))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Incomplete observations");
  }

  @Test
  void negativeMetricFailsBoundsCheck() {
    var snapshot = snapshotWithRepository(observation(), Map.of(Metric.STARS, -1L), null);
    assertThatThrownBy(
            () -> CollectorResultValidator.validate(delivery(snapshot, TaskType.STATS), statsJob()))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("outside supported bounds");
  }

  @Test
  void trafficDayBoundsAreChecked() {
    var snapshot =
        Snapshot.of(
            AT,
            true,
            Map.of(),
            null,
            List.of(new TrafficDay(LocalDate.parse("2026-06-01"), null, -1L, null, null)),
            List.of(),
            List.of(),
            null,
            null);
    assertThatThrownBy(() ->
            CollectorResultValidator.validate(delivery(snapshot, TaskType.TRAFFIC), trafficJob()))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("outside supported bounds");
  }

  @Test
  void rankingWindowMustMatchTotalResultsAndLimit() {
    var snapshot =
        Snapshot.of(
            AT, true, Map.of(), null, List.of(), List.of(), List.of(ranking(1, "101")), null, null);
    var job = searchJob(50);
    assertThatThrownBy(
            () -> CollectorResultValidator.validate(delivery(snapshot, TaskType.SEARCH_QUERY), job))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Invalid ranking window");
  }

  @Test
  void rankingPositionsMustBeContiguousAndUnique() {
    var snapshot =
        Snapshot.of(
            AT,
            true,
            Map.of(),
            null,
            List.of(),
            List.of(),
            List.of(ranking(1, "101"), ranking(3, "102")),
            2L,
            null);
    assertThatThrownBy(() ->
            CollectorResultValidator.validate(
                delivery(snapshot, TaskType.SEARCH_QUERY), searchJob(50)))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Invalid ranking positions");

    var duplicate =
        Snapshot.of(
            AT,
            true,
            Map.of(),
            null,
            List.of(),
            List.of(),
            List.of(ranking(1, "101"), ranking(2, "101")),
            2L,
            null);
    assertThatThrownBy(() ->
            CollectorResultValidator.validate(
                delivery(duplicate, TaskType.TOPIC_WATCH), searchJob(50)))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Invalid ranking positions");
  }

  @Test
  void statsRequiresRepositoryObservationMatchingJobTarget() {
    var snapshot = snapshotWithRepository(null, Map.of(), null);
    assertThatThrownBy(
            () -> CollectorResultValidator.validate(delivery(snapshot, TaskType.STATS), statsJob()))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("required");

    var mismatch =
        snapshotWithRepository(
            new RepositoryObservation(
                "999",
                "demo",
                "other/demo",
                "d",
                false,
                "PUBLIC",
                "main",
                "Java",
                false,
                false,
                1L,
                1L,
                1L,
                0L,
                "https://github.com/other/demo",
                AT,
                AT,
                AT,
                null,
                List.of(),
                null,
                null),
            Map.of(),
            null);
    assertThatThrownBy(
            () -> CollectorResultValidator.validate(delivery(mismatch, TaskType.STATS), statsJob()))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("identity mismatch");

    RepositoryObservation blankId = mock(RepositoryObservation.class);
    when(blankId.githubId()).thenReturn(" ");
    when(blankId.fullName()).thenReturn("owner/repo");
    assertThatThrownBy(() ->
            CollectorResultValidator.validate(
                delivery(snapshotWithRepository(blankId, Map.of(), null), TaskType.STATS),
                statsJob()))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("incomplete");

    RepositoryObservation blankName = mock(RepositoryObservation.class);
    when(blankName.githubId()).thenReturn("202");
    when(blankName.fullName()).thenReturn(null);
    assertThatThrownBy(() ->
            CollectorResultValidator.validate(
                delivery(snapshotWithRepository(blankName, Map.of(), null), TaskType.STATS),
                statsJob()))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("incomplete");
  }

  @Test
  void overflowBoundsAreRejectedWhileMaxIntIsAccepted() {
    long overflow = Integer.MAX_VALUE + 1L;
    var tooLarge = snapshotWithRepository(observation(), Map.of(Metric.STARS, overflow), null);
    assertThatThrownBy(
            () -> CollectorResultValidator.validate(delivery(tooLarge, TaskType.STATS), statsJob()))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("outside supported bounds");

    var atMax =
        snapshotWithRepository(observation(), Map.of(Metric.STARS, (long) Integer.MAX_VALUE), null);
    assertThatCode(
            () -> CollectorResultValidator.validate(delivery(atMax, TaskType.STATS), statsJob()))
        .doesNotThrowAnyException();

    var negativeTotal =
        Snapshot.of(
            AT, true, Map.of(), null, List.of(), List.of(), List.of(ranking(1, "101")), -1L, null);
    assertThatThrownBy(() ->
            CollectorResultValidator.validate(
                delivery(negativeTotal, TaskType.SEARCH_QUERY), searchJob(50)))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("outside supported bounds");
  }

  @Test
  void languagesRequiresObservationAndRejectsNegativeBytes() {
    var missing = snapshotWithLanguages(null);
    assertThatThrownBy(() ->
            CollectorResultValidator.validate(
                delivery(missing, TaskType.LANGUAGES), languagesJob()))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("required");

    var ok =
        snapshotWithLanguages(
            new LanguageBytesObservation(List.of(new LanguageBytes("TypeScript", 12L))));
    assertThatCode(() ->
            CollectorResultValidator.validate(delivery(ok, TaskType.LANGUAGES), languagesJob()))
        .doesNotThrowAnyException();

    LanguageBytes negative = mock(LanguageBytes.class);
    when(negative.language()).thenReturn("Go");
    when(negative.bytes()).thenReturn(-1L);
    var rejected = snapshotWithLanguages(new LanguageBytesObservation(List.of(negative)));
    assertThatThrownBy(() ->
            CollectorResultValidator.validate(
                delivery(rejected, TaskType.LANGUAGES), languagesJob()))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("outside supported bounds");
  }

  @Test
  void validRankingsAndZeroMetricBoundsPass() {
    var rankings =
        Snapshot.of(
            AT,
            true,
            Map.of(),
            null,
            List.of(),
            List.of(),
            List.of(ranking(1, "101"), ranking(2, "102")),
            2L,
            null);
    assertThatCode(() ->
            CollectorResultValidator.validate(
                delivery(rankings, TaskType.SEARCH_QUERY), searchJob(50)))
        .doesNotThrowAnyException();

    var zeroMetric = snapshotWithRepository(observation(), Map.of(Metric.STARS, 0L), null);
    assertThatCode(() ->
            CollectorResultValidator.validate(delivery(zeroMetric, TaskType.STATS), statsJob()))
        .doesNotThrowAnyException();

    var overLimit =
        Snapshot.of(
            AT,
            true,
            Map.of(),
            null,
            List.of(),
            List.of(),
            List.of(ranking(1, "101"), ranking(2, "102"), ranking(3, "103")),
            3L,
            null);
    assertThatThrownBy(() ->
            CollectorResultValidator.validate(
                delivery(overLimit, TaskType.SEARCH_QUERY), searchJob(2)))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Invalid ranking window");
  }

  private static JobRequest statsJob() {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        JOB,
        ATTEMPT,
        TaskType.STATS,
        new RepositoryTarget("202", "owner", "repo"),
        LocalDate.parse("2026-06-01"),
        1,
        Parameters.repository(),
        "rgm-results",
        AT.plusSeconds(3600));
  }

  private static JobRequest languagesJob() {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        JOB,
        ATTEMPT,
        TaskType.LANGUAGES,
        new RepositoryTarget("202", "owner", "repo"),
        LocalDate.parse("2026-06-01"),
        1,
        Parameters.repository(),
        "rgm-results",
        AT.plusSeconds(3600));
  }

  private static JobRequest trafficJob() {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        JOB,
        ATTEMPT,
        TaskType.TRAFFIC,
        new RepositoryTarget("202", "owner", "repo"),
        LocalDate.parse("2026-06-01"),
        1,
        Parameters.repository(),
        "rgm-results",
        AT.plusSeconds(3600));
  }

  private static JobRequest searchJob(int limit) {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        JOB,
        ATTEMPT,
        TaskType.SEARCH_QUERY,
        new RepositoryTarget("202", "owner", "repo"),
        LocalDate.parse("2026-06-01"),
        1,
        new Parameters("stars:>10", null, null, limit, "stars", "desc", true),
        "rgm-results",
        AT.plusSeconds(3600));
  }

  private static ResultDelivery delivery(Snapshot snapshot, TaskType type) {
    return new ResultDelivery(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        JOB,
        JOB,
        ATTEMPT,
        type,
        "202",
        JobState.SUCCEEDED,
        snapshot,
        null);
  }

  private static RankedRepository ranking(int position, String githubId) {
    return new RankedRepository(
        githubId, "org/repo", position, 5, 2, "org", "Java", "demo", null, null, null, null, true);
  }

  private static RepositoryObservation observation() {
    return new RepositoryObservation(
        "202",
        "demo",
        "owner/repo",
        "d",
        false,
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        10L,
        1L,
        2L,
        0L,
        "https://github.com/owner/repo",
        AT,
        AT,
        AT,
        null,
        List.of(),
        null,
        null);
  }

  private static Snapshot snapshotWithLanguages(LanguageBytesObservation languages) {
    return new Snapshot(
        AT, true, Map.of(), null, List.of(), List.of(), List.of(), null, null, null, List.of(),
        null, null, null, null, false, false, false, null, List.of(), List.of(), List.of(),
        List.of(), null, null, 0, List.of(), languages, null);
  }

  private static Snapshot snapshotWithRepository(
      RepositoryObservation repository, Map<Metric, Long> metrics, List<String> contributors) {
    return new Snapshot(
        AT,
        true,
        metrics,
        contributors,
        List.of(),
        List.of(),
        List.of(),
        null,
        null,
        repository,
        List.of(),
        null,
        null,
        null,
        null,
        false,
        false,
        false,
        null,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        null,
        null,
        0,
        List.of(),
        null,
        null);
  }
}

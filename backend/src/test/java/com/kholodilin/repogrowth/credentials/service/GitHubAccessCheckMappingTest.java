package com.kholodilin.repogrowth.credentials.service;

import com.kholodilin.repogrowth.credentials.util.GitHubAccessCheckMapping;
import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.AccessCheckObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.ErrorCode;
import com.kholodilin.collector.contracts.CollectorProtocol.Failure;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.credentials.util.GitHubAccessCheckMapping.Mapped;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GitHubAccessCheckMappingTest {

  @Test
  void mapsObservationOutcomesAndFailures() {
    assertThat(GitHubAccessCheckMapping.mapObservation(observation("SUCCESS")).state())
        .isEqualTo("SUCCESS");
    assertThat(GitHubAccessCheckMapping.mapObservation(observation("NO_REPOS")).state())
        .isEqualTo("NO_REPOS");
    assertThat(GitHubAccessCheckMapping.mapObservation(observation("TOKEN_REJECTED")).state())
        .isEqualTo("TOKEN_REJECTED");
    assertThat(GitHubAccessCheckMapping.mapObservation(observation("PARTIAL")).state())
        .isEqualTo("PARTIAL");
    assertThat(GitHubAccessCheckMapping.mapObservation(observation("RATE_LIMITED")).state())
        .isEqualTo("RATE_LIMITED");
    assertThat(GitHubAccessCheckMapping.mapObservation(observation("UNAVAILABLE")).state())
        .isEqualTo("UNAVAILABLE");
    assertThat(GitHubAccessCheckMapping.mapObservation(observation("OTHER")).resultCode())
        .isEqualTo("OTHER");

    assertThat(GitHubAccessCheckMapping.mapFailure(null).state()).isEqualTo("UNAVAILABLE");
    assertThat(
            GitHubAccessCheckMapping.mapFailure(
                    new Failure(ErrorCode.RATE_LIMITED, false, "rl", null))
                .state())
        .isEqualTo("RATE_LIMITED");
    assertThat(
            GitHubAccessCheckMapping.mapFailure(
                    new Failure(ErrorCode.AUTHENTICATION_FAILED, false, "auth", null))
                .state())
        .isEqualTo("TOKEN_REJECTED");
    assertThat(
            GitHubAccessCheckMapping.mapFailure(
                    new Failure(ErrorCode.SOURCE_UNAVAILABLE, true, "down", null))
                .state())
        .isEqualTo("UNAVAILABLE");
    assertThat(
            GitHubAccessCheckMapping.mapFailure(
                    new Failure(ErrorCode.DEADLINE_EXCEEDED, true, "timeout", null))
                .state())
        .isEqualTo("UNAVAILABLE");
    assertThat(
            GitHubAccessCheckMapping.mapFailure(
                    new Failure(ErrorCode.SOURCE_NOT_FOUND, false, "missing", null))
                .summary())
        .isEqualTo("missing");
  }

  @Test
  void applyDeliveryWritesMappedResults() {
    List<Mapped> written = new ArrayList<>();
    Instant at = Instant.parse("2026-12-03T12:00:00Z");

    GitHubAccessCheckMapping.applyDelivery(
        failed(new Failure(ErrorCode.PERMISSION_DENIED, false, "no", null)),
        at,
        (state, code, summary, checkedAt) -> written.add(new Mapped(state, code, summary)));
    assertThat(written).singleElement().extracting(Mapped::state).isEqualTo("TOKEN_REJECTED");

    written.clear();
    GitHubAccessCheckMapping.applyDelivery(
        succeeded(snapshotWithoutAccessCheck()),
        at,
        (state, code, summary, checkedAt) -> written.add(new Mapped(state, code, summary)));
    assertThat(written.getFirst().summary()).contains("did not return");

    written.clear();
    GitHubAccessCheckMapping.applyDelivery(
        succeeded(snapshot("SUCCESS", "ok")),
        at,
        (state, code, summary, checkedAt) -> written.add(new Mapped(state, code, summary)));
    assertThat(written.getFirst().state()).isEqualTo("SUCCESS");

    assertThat(
            GitHubAccessCheckMapping.userLastCheck(
                    UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"),
                    1L,
                    "SUCCESS",
                    at,
                    "SUCCESS",
                    "ok")
                .summary())
        .isEqualTo("ok");
    assertThat(
            GitHubAccessCheckMapping.userCheckResponse(
                    UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"),
                    1L,
                    "SUCCESS",
                    at,
                    "SUCCESS",
                    "ok",
                    true)
                .coalesced())
        .isTrue();
  }

  private static AccessCheckObservation observation(String outcome) {
    return new AccessCheckObservation(outcome, "summary-" + outcome, 0, 0, true);
  }

  private static ResultDelivery failed(Failure failure) {
    return new ResultDelivery(
        CollectorProtocol.VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.CHECK_GITHUB_ACCESS,
        null,
        JobState.FAILED,
        null,
        failure);
  }

  private static ResultDelivery succeeded(Snapshot snapshot) {
    return new ResultDelivery(
        CollectorProtocol.VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.CHECK_GITHUB_ACCESS,
        null,
        JobState.SUCCEEDED,
        snapshot,
        null);
  }

  private static Snapshot snapshot(String outcome, String summary) {
    return new Snapshot(
        Instant.parse("2026-12-03T12:00:00Z"),
        true,
        Map.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        null,
        null,
        null,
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
        new AccessCheckObservation(outcome, summary, 0, 0, true));
  }

  private static Snapshot snapshotWithoutAccessCheck() {
    return new Snapshot(
        Instant.parse("2026-12-03T12:00:00Z"),
        true,
        Map.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        null,
        null,
        null,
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
        null);
  }
}

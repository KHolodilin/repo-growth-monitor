package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.util.AccessSourcePolicy.SourceKind;
import com.kholodilin.collector.util.AccessSourcePolicy.Visibility;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccessSourceGuardTest {
  @Test
  void rejectsPublicBotForTraffic() {
    assertThatThrownBy(
            () ->
                AccessSourceGuard.assertAllowed(
                    job(TaskType.TRAFFIC), Visibility.PUBLIC, SourceKind.PUBLIC_BOT, true))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void allowsAssignedClientForTraffic() {
    assertThatCode(
            () ->
                AccessSourceGuard.assertAllowed(
                    job(TaskType.TRAFFIC),
                    Visibility.PUBLIC,
                    SourceKind.ASSIGNED_CLIENT,
                    true))
        .doesNotThrowAnyException();
  }

  @Test
  void rejectsAnonymousForSearch() {
    assertThatThrownBy(
            () ->
                AccessSourceGuard.assertAllowed(
                    job(TaskType.SEARCH_QUERY),
                    Visibility.PUBLIC,
                    SourceKind.ANONYMOUS_REST,
                    true))
        .isInstanceOf(IllegalStateException.class);
  }

  private static JobRequest job(TaskType type) {
    Parameters parameters =
        type == TaskType.SEARCH_QUERY
            ? new Parameters("q", null, null, 50, null, null, true, false)
            : Parameters.repository();
    return new JobRequest(
        2,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        type,
        new RepositoryTarget("1", "o", "r"),
        LocalDate.parse("2026-12-15"),
        1L,
        parameters,
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        null);
  }
}

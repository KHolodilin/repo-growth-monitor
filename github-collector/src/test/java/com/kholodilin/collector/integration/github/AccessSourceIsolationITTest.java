package com.kholodilin.collector.integration.github;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.util.AccessSourceGuard;
import com.kholodilin.collector.util.AccessSourcePolicy.SourceKind;
import com.kholodilin.collector.util.AccessSourcePolicy.Visibility;
import com.kholodilin.collector.util.VisibilityGeneration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * IT25/IT26/IT27-shaped (Surefire {@code *ITTest}): traffic stays on assigned client; private
 * scopes and public→private generation flips isolate recipients (A02 / U07–U09).
 */
class AccessSourceIsolationITTest {

  @Test
  void trafficNeverUsesPublicBotOrAnonymous() {
    JobRequest traffic = job(TaskType.TRAFFIC);
    assertThatThrownBy(() ->
            AccessSourceGuard.assertAllowed(
                traffic, Visibility.PUBLIC, SourceKind.PUBLIC_BOT, true))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() ->
            AccessSourceGuard.assertAllowed(
                traffic, Visibility.PUBLIC, SourceKind.ANONYMOUS_REST, true))
        .isInstanceOf(IllegalStateException.class);
    AccessSourceGuard.assertAllowed(traffic, Visibility.PUBLIC, SourceKind.ASSIGNED_CLIENT, true);
  }

  @Test
  void clientAPrivateScopeCannotSatisfyClientB() {
    var a = VisibilityGeneration.privateScope("api.github.com", "202", "client-a", "rv1", 1);
    var b = VisibilityGeneration.privateScope("api.github.com", "202", "client-b", "rv1", 1);
    assertThat(VisibilityGeneration.canPublish(a, b)).isFalse();
  }

  @Test
  void publicToPrivateDuringFetchBlocksLatePublicPublish() {
    var pub = VisibilityGeneration.publicScope("api.github.com", "202", "rv1", 1);
    var priv = VisibilityGeneration.privateScope("api.github.com", "202", "client-a", "rv1", 2);
    assertThat(VisibilityGeneration.publicPayloadStillValid(pub, priv)).isFalse();
  }

  private static JobRequest job(TaskType type) {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        type,
        new RepositoryTarget("202", "owner", "repo"),
        LocalDate.parse("2026-12-15"),
        1L,
        Parameters.repository(),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        new AuthorizationScope("ctx", "main"));
  }
}

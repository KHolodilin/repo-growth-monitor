package com.kholodilin.collector.integration.github;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.util.AccessSourceGuard;
import com.kholodilin.collector.util.AccessSourcePolicy;
import com.kholodilin.collector.util.AccessSourcePolicy.Options;
import com.kholodilin.collector.util.AccessSourcePolicy.SourceKind;
import com.kholodilin.collector.util.AccessSourcePolicy.Visibility;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * IT25-shaped: public metadata may use public bot or anonymous; traffic stays assigned; anonymous
 * principal is egress-scoped (TZ §5 / IT14 sibling).
 */
class PublicAnonymousSourceITTest {

  @Test
  void publicStatsSelectsBotOrAnonymousNeverTraffic() {
    Options bot = new Options(true, true, true);
    Options anon = new Options(true, false, true);
    assertThat(AccessSourcePolicy.select(TaskType.STATS, Visibility.PUBLIC, bot))
        .isEqualTo(SourceKind.PUBLIC_BOT);
    assertThat(AccessSourcePolicy.select(TaskType.STATS, Visibility.PUBLIC, anon))
        .isEqualTo(SourceKind.ANONYMOUS_REST);
    assertThat(AccessSourcePolicy.select(TaskType.TRAFFIC, Visibility.PUBLIC, bot))
        .isEqualTo(SourceKind.ASSIGNED_CLIENT);
  }

  @Test
  void guardAllowsAnonymousForPublicStats() {
    AccessSourceGuard.assertAllowed(
        job(TaskType.STATS), Visibility.PUBLIC, SourceKind.ANONYMOUS_REST, true);
  }

  @Test
  void anonymousQuotaIdentityIsEgressScoped() {
    assertThat(QuotaIdentityPolicy.forAnonymousEgress("nat-east"))
        .isEqualTo("github:anonymous:nat-east");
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
        Parameters.repository(true),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        new AuthorizationScope("ctx", "main"));
  }
}

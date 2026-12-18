package com.kholodilin.collector.integration.credentials;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Unclassified PATs fail closed except access-check classification probes (TZ §6.1 / E05). */
class CredentialedGitHubRequestBudgetTest {

  @Test
  void classifiedLeaseKeepsItsIdentity() {
    JobRequest job = job(TaskType.STATS);
    CredentialLease lease = lease("github:user:7");
    assertThat(CredentialedGitHubRequest.budgetIdentityFor(job, lease)).isEqualTo("github:user:7");
  }

  @Test
  void unclassifiedAccessCheckUsesSharedClassification() {
    JobRequest job = job(TaskType.CHECK_GITHUB_ACCESS);
    CredentialLease lease = lease(QuotaIdentityPolicy.UNCLASSIFIED);
    assertThat(CredentialedGitHubRequest.budgetIdentityFor(job, lease))
        .isEqualTo(QuotaIdentityPolicy.SHARED_CLASSIFICATION);
  }

  @Test
  void unclassifiedOrdinaryJobFailsClosed() {
    JobRequest job = job(TaskType.STATS);
    CredentialLease lease = lease(QuotaIdentityPolicy.UNCLASSIFIED);
    assertThatThrownBy(() -> CredentialedGitHubRequest.budgetIdentityFor(job, lease))
        .isInstanceOf(CredentialUnavailableException.class);
  }

  private static JobRequest job(TaskType type) {
    return new JobRequest(
        VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        type,
        new RepositoryTarget("1", "o", "r"),
        LocalDate.of(2030, 1, 1),
        1,
        type == TaskType.CHECK_GITHUB_ACCESS
            ? new Parameters("orbit", null, null, null, null, null)
            : Parameters.repository(),
        "rgm-results",
        Instant.parse("2030-01-01T12:00:00Z"),
        new AuthorizationScope("ctx", "owner-2"));
  }

  private static CredentialLease lease(String quotaIdentity) {
    return new CredentialLease(
        VERSION,
        "ctx",
        "owner-2",
        "1",
        "secret",
        null,
        Instant.parse("2030-01-01T12:00:00Z"),
        quotaIdentity);
  }
}

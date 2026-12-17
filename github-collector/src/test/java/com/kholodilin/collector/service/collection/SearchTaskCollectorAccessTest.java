package com.kholodilin.collector.service.collection;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SearchTaskCollectorAccessTest {

  @Test
  void publicPagesShareScopeAcrossCredentials() {
    assertThat(SearchTaskCollector.accessScope(job(true, "ctx-a", "cred-a"))).isEqualTo("public");
    assertThat(SearchTaskCollector.accessScope(job(true, "ctx-b", "cred-b"))).isEqualTo("public");
  }

  @Test
  void privatePagesKeepTheRepositoryContext() {
    assertThat(SearchTaskCollector.accessScope(job(false, "ctx-a", "cred-a")))
        .isEqualTo("ctx-a/cred-a");
    assertThat(SearchTaskCollector.accessScope(job(false, "ctx-b", "cred-b")))
        .isEqualTo("ctx-b/cred-b");
  }

  private static JobRequest job(boolean publicOnly, String context, String credential) {
    return new JobRequest(
        2,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        TaskType.SEARCH_QUERY,
        new RepositoryTarget("1000", "o", "repo"),
        LocalDate.parse("2026-12-15"),
        1L,
        new Parameters("q", null, null, 50, "stars", "desc", publicOnly, false),
        "rgm-results",
        Instant.parse("2027-01-01T00:00:00Z"),
        new AuthorizationScope(context, credential));
  }
}

package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.util.GitHubFailureKind.Kind;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * U18 — GitHub 401, service auth failures, and missing binding stay distinct from rate limits and
 * do not freeze the shared subject budget.
 */
class GitHubAuthOutcomeTest {
  private static final Instant NOW = Instant.parse("2026-01-15T12:00:00Z");

  @Test
  void github401IsAuthWithoutSubjectCooldown() {
    var d = GitHubFailureKind.classify(401, "Bad credentials", null, null, NOW);
    assertThat(d.kind()).isEqualTo(Kind.AUTH);
    assertThat(d.subjectCooldown()).isFalse();
  }

  @Test
  void permission403IsNotAuthOrPrimaryLimit() {
    var d =
        GitHubFailureKind.classify(403, "Resource not accessible by integration", null, null, NOW);
    assertThat(d.kind()).isEqualTo(Kind.PERMISSION);
    assertThat(d.subjectCooldown()).isFalse();
  }

  @Test
  void notFoundStaysLocal() {
    var d = GitHubFailureKind.classify(404, "Not Found", null, null, NOW);
    assertThat(d.kind()).isEqualTo(Kind.NOT_FOUND);
    assertThat(d.subjectCooldown()).isFalse();
  }
}

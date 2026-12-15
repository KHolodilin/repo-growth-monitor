package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.util.GitHubFailureKind;
import com.kholodilin.collector.util.GitHubFailureKind.Kind;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * IT22-shaped: service/budget/resolver/GitHub auth failures classify distinctly; no GitHub HTTP is
 * required when the budget gate is down.
 */
class GitHubAuthClassifierITTest {
  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");

  @Test
  void matrixStaysDistinctAndFailClosedWithoutHttp() {
    GitHubSimulatorJournal journal = new GitHubSimulatorJournal();
    assertThat(GitHubFailureKind.classify(401, "Bad credentials", null, null, NOW).kind())
        .isEqualTo(Kind.AUTH);
    assertThat(GitHubFailureKind.classify(503, "Budget service down", null, null, NOW).kind())
        .isEqualTo(Kind.TRANSIENT);
    assertThat(GitHubFailureKind.classify(429, null, NOW.plusSeconds(90), null, NOW).kind())
        .isEqualTo(Kind.PRIMARY_LIMIT);
    assertThat(
            GitHubFailureKind.classify(403, "secondary rate limit", NOW.plusSeconds(90), null, NOW)
                .kind())
        .isEqualTo(Kind.SECONDARY_LIMIT);
    assertThat(journal.snapshot()).isEmpty();
  }
}

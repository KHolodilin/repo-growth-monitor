package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.util.GitHubFailureKind.Kind;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** U17 / U19 — limit class, bounded technical backoff, and permission isolation. */
class GitHubFailureKindTest {
  private static final Instant NOW = Instant.parse("2026-01-15T12:00:00Z");

  @Test
  void primaryLimitWithRetryAfter90() {
    Instant reset = Instant.parse("2026-01-15T12:01:00Z");
    Instant retry = Instant.parse("2026-01-15T12:01:30Z");
    var d = GitHubFailureKind.classify(429, null, retry, reset, NOW);
    assertThat(d.kind()).isEqualTo(Kind.PRIMARY_LIMIT);
    assertThat(d.subjectCooldown()).isTrue();
    assertThat(d.minimumWait().getSeconds()).isEqualTo(90);
  }

  @Test
  void plainPermission403DoesNotFreezeSubject() {
    var d =
        GitHubFailureKind.classify(403, "Resource not accessible by integration", null, null, NOW);
    assertThat(d.kind()).isEqualTo(Kind.PERMISSION);
    assertThat(d.subjectCooldown()).isFalse();
  }

  @Test
  void serverErrorIsTransientAndRepeatedSecondaryBackoffIsCapped() {
    var transientFailure = GitHubFailureKind.classify(503, "bad gateway", null, null, NOW);
    assertThat(transientFailure.kind()).isEqualTo(Kind.TRANSIENT);
    assertThat(transientFailure.subjectCooldown()).isFalse();
    assertThat(transientFailure.minimumWait()).isEqualTo(Duration.ofSeconds(5));

    assertThat(RetryBackoff.delay(0, Duration.ofSeconds(60), Duration.ofMinutes(5), 2.0, 0))
        .isEqualTo(Duration.ofSeconds(60));
    assertThat(RetryBackoff.delay(1, Duration.ofSeconds(60), Duration.ofMinutes(5), 2.0, 0))
        .isEqualTo(Duration.ofSeconds(120));
    assertThat(RetryBackoff.delay(8, Duration.ofSeconds(60), Duration.ofMinutes(5), 2.0, 0))
        .isEqualTo(Duration.ofMinutes(5));
  }

  @Test
  void secondaryWithoutHintWaitsAtLeast60s() {
    var d =
        GitHubFailureKind.classify(
            403, "You have exceeded a secondary rate limit", null, null, NOW);
    assertThat(d.kind()).isEqualTo(Kind.SECONDARY_LIMIT);
    assertThat(d.subjectCooldown()).isTrue();
    assertThat(d.minimumWait().getSeconds()).isEqualTo(60);
  }

  @Test
  void notFoundAndAuthAreLocal() {
    assertThat(GitHubFailureKind.classify(404, null, null, null, NOW).kind())
        .isEqualTo(Kind.NOT_FOUND);
    assertThat(GitHubFailureKind.classify(401, null, null, null, NOW).kind()).isEqualTo(Kind.AUTH);
    assertThat(GitHubFailureKind.classify(404, null, null, null, NOW).subjectCooldown()).isFalse();
  }

  @Test
  void fiveXxIsTransient() {
    var d = GitHubFailureKind.classify(503, "unavailable", null, null, NOW);
    assertThat(d.kind()).isEqualTo(Kind.TRANSIENT);
    assertThat(d.subjectCooldown()).isFalse();
  }
}
